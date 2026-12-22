package org.kduda.greedy.app.runs

import io.kotest.assertions.withClue
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.rules.JdbcDatasets
import org.kduda.greedy.rules.JdbcSource
import org.kduda.greedy.testing.containers.SparkConnectContainer
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/** Closing a run's session stops a JDBC read in the middle, in Spark and in PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class JdbcCancelIT {
	@Autowired
	private lateinit var sessions: SparkSessions

	@Autowired
	private lateinit var properties: GreedyProperties

	@Test
	fun `a read whose session is closed ends soon and leaves no connection and no password behind`() {
		SparkStack.execute(
			"insert into dataset_rows select $DATASET, i, array[i::text, 'some value', 'y'] from generate_series(1, $ROWS) i",
		)
		try {
			val run = SparkStack.looseRun()
			val session = sessions.open(run)
			val source = properties.spark.run { JdbcSource(jdbcUrl, jdbcUser, jdbcPassword, fetchSize) }
			val rows = JdbcDatasets.read(session, source, DATASET, arrayOf("a", "b", "d"), ROWS, 2)
			// Every row read is combined with many others, so that the read takes minutes on any machine
			val slow = rows.crossJoin(session.range(COMBINATIONS)).where("length(a) + length(b) + id > 0")
			val count =
				CompletableFuture.supplyAsync {
					// A thread older than the session does not carry its tag: the read must be stopped without it
					session.clearTags()
					slow.count()
				}
			SparkStack.eventually(CONNECTION_SECONDS) { connections() > 0 } shouldBe true
			Thread.sleep(UNDER_WAY)
			count.isDone shouldBe false

			val closing = System.nanoTime()
			sessions.close(run, session)
			val end = runCatching { count.get(LIMIT_SECONDS, TimeUnit.SECONDS) }.exceptionOrNull()

			withClue("$end, caused by ${end?.cause}") { (end is ExecutionException) shouldBe true }
			val ended = (System.nanoTime() - closing) / NANOS_PER_MILLI
			ended shouldBeLessThan LIMIT_SECONDS * MILLIS
			SparkStack.eventually(CONNECTION_SECONDS) { connections() == 0L } shouldBe true
			val closed = (System.nanoTime() - closing) / NANOS_PER_MILLI
			println("JDBC cancel: the read ended after $ended ms, its connections after $closed ms")
			SparkConnectContainer.shared.logs.contains(TestStack.SPARK_PASSWORD) shouldBe false
		} finally {
			SparkStack.execute("delete from dataset_rows where dataset_id = $DATASET")
		}
	}

	private fun connections() = SparkStack.single("select count(*) from pg_stat_activity where usename = 'greedy_spark'")

	companion object {
		/** No dataset has it: ids count up from 1. */
		private const val DATASET = 9_000_000_000L
		private const val ROWS = 3_000_000L
		private const val COMBINATIONS = 100_000L
		private const val UNDER_WAY = 2000L
		private const val LIMIT_SECONDS = 15L
		private const val CONNECTION_SECONDS = 30
		private const val MILLIS = 1000L
		private const val NANOS_PER_MILLI = 1_000_000L

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) = SparkStack.register(registry)
	}
}
