package org.kduda.greedy.app.runs

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.apache.spark.sql.Row
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.app.export.Condition
import org.kduda.greedy.app.export.Rule
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.RuleInduction
import org.kduda.greedy.rules.RuleStatistics
import org.kduda.greedy.testing.containers.SparkConnectContainer
import org.kduda.greedy.testing.containers.TestStack
import org.kduda.greedy.testing.golden.GoldenCorpus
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
	private lateinit var progress: RunProgress

	@Autowired
	private lateinit var sessions: SparkSessions

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var deletion: DatasetDeletion

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val testRuns by lazy { TestRuns(runs, progress) }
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
		val run = testRuns.started(owner, sample(), Mode.INFORMATION_SYSTEM, Heuristic.M)
		SparkStack.execute("revoke insert on rules from greedy_spark")
		try {
			executor.execute(run)
		} finally {
			SparkStack.execute("grant insert on rules to greedy_spark")
		}

		val ended = runs.find(owner, run.id).shouldNotBeNull()
		ended.status shouldBe RunStatus.FAILED
		ended.errorCode shouldBe "internal"
		stored(run.id).shouldBeEmpty()
	}

	@Test
	fun `a run that fails after Spark has written its rules leaves none of them`() {
		val run = testRuns.started(owner, sample(), Mode.INFORMATION_SYSTEM, Heuristic.M)
		// The statistics are stored last, once the rules are committed and counted
		SparkStack.execute("revoke insert on run_statistics from greedy_app")
		try {
			executor.execute(run)
		} finally {
			SparkStack.execute("grant insert on run_statistics to greedy_app")
		}

		val ended = runs.find(owner, run.id).shouldNotBeNull()
		ended.status shouldBe RunStatus.FAILED
		ended.errorCode shouldBe "internal"
		stored(run.id).shouldBeEmpty()
		runs.statistics(owner, run.id).shouldBeEmpty()
	}

	@Test
	fun `Spark records the run's reads and writes without the database password`() {
		val run = testRuns.started(owner, sample(), Mode.INFORMATION_SYSTEM, Heuristic.M)

		executor.execute(run)

		val server = SparkConnectContainer.shared
		SparkStack.eventually(WAIT_SECONDS) { server.eventsWith("greedy_spark").isNotEmpty() } shouldBe true
		server.eventsWith(TestStack.SPARK_PASSWORD).map { it.take(EVENT_NAME) }.shouldBeEmpty()
		server.logs.contains(TestStack.SPARK_PASSWORD) shouldBe false
	}

	@Test
	fun `a run that a stopped app left going is stopped in Spark and has failed`() {
		val run = testRuns.started(owner, sample(), Mode.DECISION_TABLE, Heuristic.M)
		SparkStack.execute("insert into rules values (${run.id.value}, ${owner.value}, 1, '{0}', '{1}', 'y', 1, 1)")
		val session = sessions.open(run)
		val query = CompletableFuture.supplyAsync { session.sql(ENDLESS).collectAsList() }
		Thread.sleep(UNDER_WAY)
		query.isDone shouldBe false

		executor.abandon(run)

		runCatching { query.get(STOPPED_SECONDS, TimeUnit.SECONDS) }.exceptionOrNull()!!::class shouldBe
			ExecutionException::class
		val ended = runs.find(owner, run.id).shouldNotBeNull()
		ended.status shouldBe RunStatus.FAILED
		ended.errorCode shouldBe "interrupted"
		stored(run.id).shouldBeEmpty()
	}

	@Test
	fun `a dataset deleted while its run is going is gone once the run has ended, with its rules`() {
		// Large enough to be going for seconds
		val dataset = stored(GoldenCorpus.fromSystemProperties().input("fixtures/tic-tac-toe"))
		val run = testRuns.started(owner, dataset, Mode.INFORMATION_SYSTEM, Heuristic.M)
		val going = CompletableFuture.runAsync { executor.execute(run) }
		SparkStack.eventually(WAIT_SECONDS) { runs.find(owner, run.id)?.status == RunStatus.RUNNING } shouldBe true

		deletion.request(owner, dataset) shouldBe true
		runs.find(owner, run.id)?.status shouldBe RunStatus.RUNNING
		going.get(WAIT_SECONDS.toLong(), TimeUnit.SECONDS)

		SparkStack.eventually(WAIT_SECONDS) { store.find(owner, dataset) == null } shouldBe true
		runs.find(owner, run.id) shouldBe null
		stored(run.id).shouldBeEmpty()
	}

	/** Compares a run on the stored [file] with the engine on the file itself; returns the number of rules. */
	private fun sameAsFromTheFile(
		file: Path,
		mode: Mode,
	): Int {
		val table = InputTables.read(file)
		val run = testRuns.started(owner, stored(file), mode, Heuristic.M)

		executor.execute(run)

		runs.find(owner, run.id)?.status shouldBe RunStatus.SUCCEEDED
		val session = sessions.open(SparkStack.looseRun())
		try {
			val induced = RuleInduction.induce(InputFrames.of(session, table), mode, Heuristic.M)
			stored(run.id).map { it.named(table.columns) }.sortedBy { it.toString() } shouldBe
				InputFrames.rules(induced).sortedBy { it.toString() }
			runs.statistics(owner, run.id).associateBy { table.columns[it.decisionAttribute] } shouldBe
				RuleStatistics.summarize(induced).collectAsList().associate { row ->
					val attribute = row.getAs<String>("decision_attribute")
					attribute to statistics(table.columns.indexOf(attribute), row)
				}
		} finally {
			session.close()
		}
		return stored(run.id).size
	}

	private fun sample(): DatasetId = stored(GoldenCorpus.fromSystemProperties().input("fixtures/paper-sample"))

	private fun stored(file: Path): DatasetId = store.store(owner, "${file.fileName}", Files.newInputStream(file))

	private data class StoredRule(
		val owner: OwnerId,
		val attribute: Int,
		val attributes: List<Int>,
		val values: List<String>,
		val decision: String,
		val support: Long,
		val length: Int,
	) {
		fun named(columns: List<String>): Rule {
			length shouldBe attributes.size
			val conditions = attributes.zip(values) { attribute, value -> Condition(columns[attribute], value) }
			return Rule(columns[attribute], conditions, decision, support)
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
