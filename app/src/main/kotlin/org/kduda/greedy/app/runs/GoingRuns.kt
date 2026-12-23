package org.kduda.greedy.app.runs

import org.apache.spark.sql.SparkSession
import org.kduda.greedy.app.domain.RunId
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/** Ends a run from inside, because it was stopped. */
class Stopped : RuntimeException()

/**
 * The runs this process executes, and which of them are to stop. A run is here before it is RUNNING in the database and
 * until it is not, so a RUNNING run that is not here has nobody who executes it.
 */
@Component
class GoingRuns(
	private val sessions: SparkSessions,
) {
	private class Going {
		@Volatile
		var stopped = false

		/** What to interrupt; null before the run has a session and after it gives it up. */
		@Volatile
		var interrupt: (() -> Unit)? = null

		@Volatile
		var closing = false
	}

	private val going = ConcurrentHashMap<RunId, Going>()

	fun ids(): Set<RunId> = going.keys.toSet()

	fun add(id: RunId) {
		going[id] = Going()
	}

	fun remove(id: RunId) {
		going -= id
	}

	/** Marks a run to be stopped, which happens at its next [check] or [interrupt]. Nothing when it is not going. */
	fun stop(id: RunId) {
		going[id]?.stopped = true
	}

	fun isStopped(id: RunId): Boolean = going[id]?.stopped == true

	/** Whether what the run does in Spark still matters: it is not to stop, and its session not about to be closed. */
	fun isWorking(id: RunId): Boolean = going[id]?.let { !it.stopped && !it.closing } == true

	/** @throws Stopped when the run is to stop */
	fun check(id: RunId) {
		if (isStopped(id)) throw Stopped()
	}

	/** From now on [run] can be interrupted in [session]. */
	fun opened(
		run: Run,
		session: SparkSession,
	) {
		going[run.id]?.interrupt = { sessions.interrupt(run, session) }
	}

	/** The session of [run] is about to be closed. */
	fun closing(run: Run) {
		going[run.id]?.apply {
			interrupt = null
			closing = true
		}
	}

	/**
	 * Interrupts what the runs to stop do in Spark. Again and again until they have ended, because an interrupt that
	 * arrives between two operations stops nothing.
	 */
	@Scheduled(fixedDelayString = EVERY_SECOND)
	fun interrupt() = going.values.filter { it.stopped }.forEach { it.interrupt?.invoke() }

	private companion object {
		const val EVERY_SECOND = "PT1S"
	}
}
