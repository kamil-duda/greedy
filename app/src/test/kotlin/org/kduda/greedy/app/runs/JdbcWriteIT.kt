package org.kduda.greedy.app.runs

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.JdbcRules
import org.kduda.greedy.rules.JdbcSource
import org.kduda.greedy.rules.Mode
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

/** The rate at which Spark writes rules, with the app's partitions and batches. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class JdbcWriteIT {
	@Autowired
	private lateinit var sessions: SparkSessions

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var progress: RunProgress

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var properties: GreedyProperties

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	@Test
	fun `every rule written arrives`() {
		val owner = TestUsers.create(jdbc, "writes")
		val run =
			TestRuns(
				runs,
				progress,
			).created(owner, store.store(owner, "x.csv", CSV.byteInputStream()), Mode.DECISION_TABLE, Heuristic.M)
		val spark = properties.spark
		val source = JdbcSource(spark.jdbcUrl, spark.jdbcUser, spark.jdbcPassword, spark.fetchSize)
		val loose = SparkStack.looseRun()
		val session = sessions.open(loose)
		try {
			val rules = session.sql(GENERATED)
			session.sql("select 1").count()

			val start = System.nanoTime()
			JdbcRules.append(
				rules,
				source,
				COLUMNS,
				run.value,
				owner.value,
				spark.writePartitions,
				spark.writeBatchSize,
			)
			val seconds = (System.nanoTime() - start) / NANOS

			SparkStack.single("select count(*) from rules where run_id = ${run.value}") shouldBe RULES
			println("JDBC write: $RULES rules in %.1f s, %.0f rules/s".format(seconds, RULES / seconds))
		} finally {
			sessions.close(loose, session)
		}
	}

	companion object {
		private const val CSV = "a,b,c,d\n1,2,3,y\n"
		private val COLUMNS = arrayOf("a", "b", "c", "d")
		private const val RULES = 200_000L
		private const val NANOS = 1e9
		private const val GENERATED =
			"select 'd' as decision_attribute, array(named_struct('attribute', 'a', 'value', cast(id as string)), " +
				"named_struct('attribute', 'b', 'value', 'some value'), " +
				"named_struct('attribute', 'c', 'value', cast(id % 10 as string))) as conditions, " +
				"cast(id % 5 as string) as decision, id as support from range(0, $RULES)"

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) = SparkStack.register(registry)
	}
}
