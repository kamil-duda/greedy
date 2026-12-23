package org.kduda.greedy.app.runs

import org.apache.spark.sql.SparkSession
import org.apache.spark.sql.connect.client.RetryPolicy
import org.apache.spark.sql.connect.client.SparkConnectClient
import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.RunId
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import scala.Option
import scala.concurrent.duration.FiniteDuration
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.apache.spark.sql.connect.SparkSession as ConnectSession
import scala.collection.immutable.`List$` as ScalaList

/**
 * A Spark Connect session per run. Its id follows from the run, so that another process can end it: interrupts work
 * only inside their own session. The server never opens a closed session again, and run ids start over in a new
 * database, so the id also depends on when the run was created.
 */
@Component
@CoveredByIntegrationTests
class SparkSessions(
	private val properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/**
	 * The run's session. What the calling thread does in it carries a tag naming the run, which Spark's UI shows. Only
	 * for that: a tag belongs to a thread, so stopping a run means interrupting its whole session.
	 *
	 * When Spark cannot be reached, the session tries again for as long as the settings say, but only while
	 * [isWorking]: a run that is to stop, or whose session is only to be closed, waits for nothing.
	 */
	fun open(
		run: Run,
		isWorking: () -> Boolean = { true },
	): SparkSession = session(client(run).retryPolicy(retries(isWorking))).apply { addTag(tag(run.id)) }

	/** Stops what still runs in [session] and ends it. Problems are logged: the run's outcome does not depend on them. */
	fun close(
		run: Run,
		session: SparkSession,
	) = quietly(run) {
		session.use { it.interruptAll() }
	}

	/** Stops what [session] does right now. */
	fun interrupt(
		run: Run,
		session: SparkSession,
	) = quietly(run) { session.interruptAll() }

	/** Ends the run's session as another process left it. Tries once: at startup an unreachable server must not block. */
	fun release(run: Run) =
		quietly(run) {
			session(client(run).retryPolicy(ScalaList.`MODULE$`.empty())).use { it.interruptAll() }
		}

	/** The client's own policy, whose pauses grow to a minute, with pauses of at most [LONGEST_PAUSE]. */
	private fun retries(isWorking: () -> Boolean): RetryPolicy {
		val default = RetryPolicy.defaultPolicy()
		val pauses = properties.spark.retryFor.toMillis() / LONGEST_PAUSE.toMillis() + FIRST_PAUSES
		return default.copy(
			Option.apply(pauses.toInt()),
			default.initialBackoff(),
			Option.apply(FiniteDuration(LONGEST_PAUSE.toMillis(), TimeUnit.MILLISECONDS)),
			default.backoffMultiplier(),
			default.jitter(),
			default.minJitterThreshold(),
			{ problem -> isWorking() && default.canRetry().apply(problem) as Boolean },
			default.name(),
			default.recognizeServerRetryDelay(),
			default.maxServerRetryDelay(),
		)
	}

	private fun session(client: SparkConnectClient.Builder): SparkSession =
		ConnectSession.builder().client(client.build()).create()

	private fun client(run: Run): SparkConnectClient.Builder =
		SparkConnectClient
			.builder()
			.connectionString(properties.spark.connectUrl)
			.userId(USER)
			.userName(USER)
			.sessionId(UUID.nameUUIDFromBytes("${tag(run.id)} ${run.createdAt}".toByteArray()).toString())

	@Suppress("TooGenericExceptionCaught") // whatever the client throws, the run must reach its final status
	private fun quietly(
		run: Run,
		action: () -> Unit,
	) = try {
		action()
	} catch (e: Exception) {
		log.warn("The Spark session of run {} could not be interrupted or ended", run.id.value, e)
	}

	private companion object {
		/** The session's user on the server: with the session id it names the session. */
		const val USER = "greedy"
		val LONGEST_PAUSE: Duration = Duration.ofSeconds(5)

		/** The pauses before the longest: 0.05, 0.2, 0.8 and 3.2 s. */
		const val FIRST_PAUSES = 4

		fun tag(id: RunId): String = "run-${id.value}"
	}
}
