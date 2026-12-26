package org.kduda.greedy.app.acceptance

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.datasets.Ingestion
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.app.export.ExportService
import org.kduda.greedy.app.export.LegacyFormats
import org.kduda.greedy.app.export.Rule
import org.kduda.greedy.app.export.RuleFormat
import org.kduda.greedy.app.runs.GoingRuns
import org.kduda.greedy.app.runs.InputFrames
import org.kduda.greedy.app.runs.RunExecutor
import org.kduda.greedy.app.runs.RunProgress
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.RunStatus
import org.kduda.greedy.app.runs.SparkSessions
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.app.runs.TestRuns
import org.kduda.greedy.app.runs.execute
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.JdbcRules
import org.kduda.greedy.rules.JdbcSource
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.RuleInduction
import org.kduda.greedy.testing.golden.InputTables
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * Larger datasets through the local stack (`make acceptance`): stored in its PostgreSQL, induced on its Spark
 * services, downloaded and compared with the engine on the file itself. The numbers go to standard output, prefixed
 * `ACCEPTANCE`. Each test deletes its user, datasets and runs.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class StackAcceptanceTest {
	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var ingestion: Ingestion

	@Autowired
	private lateinit var deletion: DatasetDeletion

	@Autowired
	private lateinit var executor: RunExecutor

	@Autowired
	private lateinit var going: GoingRuns

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var progress: RunProgress

	@Autowired
	private lateinit var exports: ExportService

	@Autowired
	private lateinit var sessions: SparkSessions

	@Autowired
	private lateinit var properties: GreedyProperties

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val testRuns by lazy { TestRuns(runs, progress) }
	private val owner: OwnerId by lazy { TestUsers.create(jdbc, "acceptance") }

	@AfterEach
	fun cleanUp() {
		val left = jdbc.queryForList("select id from datasets where owner_id = ?", Long::class.java, owner.value)
		left.forEach { deletion.request(owner, DatasetId(checkNotNull(it))) }
		val gone = SparkStack.eventually(WAIT_SECONDS) { left.all { store.find(owner, DatasetId(checkNotNull(it))) == null } }
		check(gone) { "datasets $left are still there" }
		jdbc.update("delete from users where id = ?", owner.value)
	}

	@ParameterizedTest
	@ValueSource(strings = ["nursery", "mushroom"])
	fun `the rules downloaded are those of the file`(name: String) {
		val file = Path.of(System.getProperty("greedy.repo.root"), "datasets", "uci", "$name.csv")
		val dataset = stored(name, file)
		for ((mode, heuristic) in listOf(Mode.DECISION_TABLE to Heuristic.M, Mode.INFORMATION_SYSTEM to Heuristic.MAX_COV)) {
			val what = "$name ${mode.code()} ${heuristic.code()}"
			val run = testRuns.started(owner, dataset.id, mode, heuristic)
			// The app logs the time of each step
			timed("$what: run in all") { executor.execute(run, going) }
			withClue(what) { runs.find(owner, run.id)?.status shouldBe RunStatus.SUCCEEDED }

			val downloaded = timed("$what: download") { downloaded(run.id) }
			val expected = timed("$what: the engine on the file, without PostgreSQL") { induced(file, mode, heuristic) }

			downloaded.shouldNotBeEmpty()
			report("$what: ${downloaded.size} rules")
			withClue(what) { downloaded.sorted() shouldBe expected.sorted() }
		}
	}

	@Test
	fun `a million rules are written`() {
		val dataset = store.find(owner, store.store(owner, "x.csv", "a,b,c,d\n1,2,3,y\n".byteInputStream()))!!
		val run = testRuns.created(owner, dataset.id, Mode.DECISION_TABLE, Heuristic.M)
		val spark = properties.spark
		val source = JdbcSource(spark.jdbcUrl, spark.jdbcUser, spark.jdbcPassword, spark.fetchSize)
		val loose = SparkStack.looseRun()
		val session = sessions.open(loose)
		try {
			val rules = session.sql(GENERATED)
			timed("write $GENERATED_RULES generated rules") {
				JdbcRules.append(
					rules,
					source,
					dataset.columns!!.toTypedArray(),
					run.value,
					owner.value,
					spark.writePartitions,
					spark.writeBatchSize,
				)
			}
		} finally {
			sessions.close(loose, session)
		}
		progress.storedRules(run) shouldBe GENERATED_RULES
	}

	private fun stored(
		name: String,
		file: Path,
	): Dataset {
		val id = store.create(owner, "$name.csv", Files.size(file), null)
		timed("$name: store") { Files.newInputStream(file).use { store.storeOriginal(id, it) } }
		timed("$name: prepare") { ingestion.prepare(id) }
		return store.find(owner, id)!!.also { it.status shouldBe DatasetStatus.READY }
	}

	private fun downloaded(run: RunId): List<String> =
		ByteArrayOutputStream()
			.also(exports.download(owner, run, RuleFormat.RSES_RULES_ONLY).writeTo)
			.toString(Charsets.UTF_8)
			.lines()
			.filter { it.isNotEmpty() }

	private fun induced(
		file: Path,
		mode: Mode,
		heuristic: Heuristic,
	): List<String> {
		val run = SparkStack.looseRun()
		val session = sessions.open(run)
		try {
			val induced = RuleInduction.induce(InputFrames.of(session, InputTables.read(file)), mode, heuristic)
			return InputFrames.rules(induced).map(::line)
		} finally {
			sessions.close(run, session)
		}
	}

	private fun line(rule: Rule): String =
		StringBuilder()
			.also {
				LegacyFormats.write(RuleFormat.RSES_RULES_ONLY, sequenceOf(rule), it)
			}.toString()
			.removeSuffix("\n")

	private fun <T> timed(
		what: String,
		action: () -> T,
	): T {
		val start = System.nanoTime()
		return action().also { report("$what: %.1f s".format((System.nanoTime() - start) / NANOS)) }
	}

	private fun report(line: String) = println("ACCEPTANCE $line")

	private companion object {
		const val NANOS = 1e9
		const val WAIT_SECONDS = 120
		const val GENERATED_RULES = 1_000_000L
		const val GENERATED =
			"select 'd' as decision_attribute, array(named_struct('attribute', 'a', 'value', cast(id as string)), " +
				"named_struct('attribute', 'b', 'value', 'some value'), " +
				"named_struct('attribute', 'c', 'value', cast(id % 10 as string))) as conditions, " +
				"cast(id % 5 as string) as decision, id as support from range(0, $GENERATED_RULES)"

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("greedy.uploads.directory") { directory }
			// the test runs its searches itself
			registry.add("greedy.searches.at-once") { 0 }
		}
	}
}
