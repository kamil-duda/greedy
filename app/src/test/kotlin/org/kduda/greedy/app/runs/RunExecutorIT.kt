package org.kduda.greedy.app.runs

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.apache.spark.sql.Row
import org.apache.spark.sql.RowFactory
import org.apache.spark.sql.types.DataTypes
import org.apache.spark.sql.types.StructType
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.RuleInduction
import org.kduda.greedy.rules.RuleStatistics
import org.kduda.greedy.testing.containers.SparkConnectContainer
import org.kduda.greedy.testing.containers.TestStack
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.InputTable
import org.kduda.greedy.testing.golden.InputTables
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.io.path.writeText

/** Runs of the engine on stored datasets: read from PostgreSQL and written back by Spark's executors. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class RunExecutorIT {
	@Autowired
	private lateinit var executor: RunExecutor

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var sessions: SparkSessions

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var deletion: DatasetDeletion

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val owner by lazy { TestUsers.create(jdbc, "runs") }

	@Test
	fun `the rules of a stored dataset are those of its file, and so are their statistics`() {
		val awkward = Files.createTempFile("awkward", ".csv").apply { writeText(AWKWARD) }
		val files = listOf(GoldenCorpus.fromSystemProperties().input("fixtures/paper-sample"), awkward)

		for (file in files) {
			for (mode in Mode.entries) {
				withClue("${file.fileName} ${mode.code()}") {
					val rules = sameAsFromTheFile(file, mode)
					// The sample has a single decision, so no rules in mode dt
					(rules > 0) shouldBe (file == awkward || mode == Mode.INFORMATION_SYSTEM)
				}
			}
		}
	}

	@Test
	fun `a run that Spark cannot write ends FAILED without rules`() {
		// In mode dt the sample has a single decision, so no rules to write
		val id = executor.create(owner, sample(), Mode.INFORMATION_SYSTEM, Heuristic.M)
		SparkStack.execute("revoke insert on rules from greedy_spark")
		try {
			executor.execute(owner, id)
		} finally {
			SparkStack.execute("grant insert on rules to greedy_spark")
		}

		val run = runs.find(owner, id).shouldNotBeNull()
		run.status shouldBe RunStatus.FAILED
		run.errorCode shouldBe "internal"
		stored(id).shouldBeEmpty()
	}

	@Test
	fun `Spark records the run's reads and writes without the database password`() {
		val id = executor.create(owner, sample(), Mode.INFORMATION_SYSTEM, Heuristic.M)

		executor.execute(owner, id)

		val server = SparkConnectContainer.shared
		SparkStack.eventually(WAIT_SECONDS) { server.eventsWith("greedy_spark").isNotEmpty() } shouldBe true
		server.eventsWith(TestStack.SPARK_PASSWORD).map { it.take(EVENT_NAME) }.shouldBeEmpty()
		server.logs.contains(TestStack.SPARK_PASSWORD) shouldBe false
	}

	@Test
	fun `a run the stopped app left going is stopped in Spark and has failed`() {
		val id = executor.create(owner, sample(), Mode.DECISION_TABLE, Heuristic.M)
		runs.start(id) shouldBe true
		SparkStack.execute("insert into rules values (${id.value}, ${owner.value}, 1, '{0}', '{1}', 'y', 1, 1)")
		val session = sessions.open(runs.find(owner, id)!!)
		val query = CompletableFuture.supplyAsync { session.sql(ENDLESS).collectAsList() }
		Thread.sleep(UNDER_WAY)
		query.isDone shouldBe false

		executor.recover()

		runCatching { query.get(STOPPED_SECONDS, TimeUnit.SECONDS) }.exceptionOrNull()!!::class shouldBe
			ExecutionException::class
		val run = runs.find(owner, id).shouldNotBeNull()
		run.status shouldBe RunStatus.FAILED
		run.errorCode shouldBe "interrupted"
		stored(id).shouldBeEmpty()
	}

	@Test
	fun `a dataset deleted while its run is going is gone once the run has ended, with its rules`() {
		// Large enough to be going for seconds
		val dataset = stored(GoldenCorpus.fromSystemProperties().input("fixtures/tic-tac-toe"))
		val id = executor.create(owner, dataset, Mode.INFORMATION_SYSTEM, Heuristic.M)
		val going = CompletableFuture.runAsync { executor.execute(owner, id) }
		SparkStack.eventually(WAIT_SECONDS) { runs.find(owner, id)?.status == RunStatus.RUNNING } shouldBe true

		deletion.request(owner, dataset) shouldBe true
		runs.find(owner, id)?.status shouldBe RunStatus.RUNNING
		going.get(WAIT_SECONDS.toLong(), TimeUnit.SECONDS)

		SparkStack.eventually(WAIT_SECONDS) { store.find(owner, dataset) == null } shouldBe true
		runs.find(owner, id) shouldBe null
		stored(id).shouldBeEmpty()
	}

	/** Compares a run on the stored [file] with the engine on the file itself; returns the number of rules. */
	private fun sameAsFromTheFile(
		file: Path,
		mode: Mode,
	): Int {
		val table = InputTables.read(file)
		val id = executor.create(owner, stored(file), mode, Heuristic.M)

		executor.execute(owner, id)

		runs.find(owner, id)?.status shouldBe RunStatus.SUCCEEDED
		val session = sessions.open(SparkStack.looseRun())
		try {
			val induced = RuleInduction.induce(session.createDataFrame(rows(table), schema(table)), mode, Heuristic.M)
			stored(id).map { it.named(table.columns) }.sortedBy { it.toString() } shouldBe
				induced.collectAsList().map(::rule).sortedBy { it.toString() }
			runs.statistics(owner, id).associateBy { table.columns[it.decisionAttribute] } shouldBe
				RuleStatistics.summarize(induced).collectAsList().associate { row ->
					val attribute = row.getAs<String>("decision_attribute")
					attribute to statistics(table.columns.indexOf(attribute), row)
				}
		} finally {
			session.close()
		}
		return stored(id).size
	}

	private fun sample(): DatasetId = stored(GoldenCorpus.fromSystemProperties().input("fixtures/paper-sample"))

	private fun stored(file: Path): DatasetId = store.store(owner, "${file.fileName}", Files.newInputStream(file))

	private data class NamedRule(
		val attribute: String,
		val conditions: List<Pair<String, String>>,
		val decision: String,
		val support: Long,
	)

	private data class StoredRule(
		val owner: OwnerId,
		val attribute: Int,
		val attributes: List<Int>,
		val values: List<String>,
		val decision: String,
		val support: Long,
		val length: Int,
	) {
		fun named(columns: List<String>): NamedRule {
			length shouldBe attributes.size
			return NamedRule(columns[attribute], attributes.map(columns::get).zip(values), decision, support)
		}
	}

	private fun stored(id: RunId): List<StoredRule> =
		TestStack.superuser().use { connection ->
			connection.createStatement().use { statement ->
				statement.executeQuery("select * from rules where run_id = ${id.value}").use { row ->
					buildList {
						while (row.next()) {
							add(
								StoredRule(
									OwnerId(row.getLong("owner_id")),
									row.getInt("decision_attr"),
									(row.getArray("condition_attrs").array as Array<*>).map { it as Int },
									(row.getArray("condition_values").array as Array<*>).map { it as String },
									row.getString("decision"),
									row.getLong("support"),
									row.getInt("length"),
								),
							)
						}
					}
				}
			}
		}

	private fun rule(row: Row) =
		NamedRule(
			row.getAs("decision_attribute"),
			row.getList<Row>(row.fieldIndex("conditions")).map { it.getString(0) to it.getString(1) },
			row.getAs("decision"),
			row.getAs("support"),
		)

	private fun statistics(
		attribute: Int,
		row: Row,
	) = RunStatistics(
		attribute,
		row.getAs("rules"),
		row.getAs("coverage_min"),
		row.getAs("coverage_max"),
		row.getAs("coverage_sum"),
		row.getAs("length_min"),
		row.getAs("length_max"),
		row.getAs("length_sum"),
	)

	private fun rows(table: InputTable): List<Row> = table.rows.map { RowFactory.create(*it.toTypedArray()) }

	private fun schema(table: InputTable): StructType =
		DataTypes.createStructType(table.columns.map { DataTypes.createStructField(it, DataTypes.StringType, true) })

	companion object {
		private const val ENDLESS = "select count(*) from range(0, 100000000000000) where id % 7 = 3"
		private const val UNDER_WAY = 3000L
		private const val STOPPED_SECONDS = 15L
		private const val WAIT_SECONDS = 60
		private const val EVENT_NAME = 100

		/** Names and values that mean something to COPY, arrays, SQL or Spark. */
		private val AWKWARD =
			listOf(
				"a.b" to "d",
				"NULL" to "y",
				"\\N" to "n",
				"{a,b}" to "y",
				"say \"hi\"" to "n",
				"back\\slash" to "y",
				"it's" to "n",
				"two\nlines" to "y",
				"lone\rCR" to "n",
				"  padded  " to "y",
				"" to "n",
				"ą" to "y",
				"😀" to "n",
			).joinToString("") { (value, decision) -> "\"${value.replace("\"", "\"\"")}\",$decision\n" }

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) = SparkStack.register(registry)
	}
}
