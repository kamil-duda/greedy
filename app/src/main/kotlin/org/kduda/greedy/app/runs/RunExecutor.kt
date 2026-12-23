package org.kduda.greedy.app.runs

import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.StorageJobs
import org.kduda.greedy.rules.RoundListener
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/** Runs heuristics on stored datasets. */
@Service
class RunExecutor(
	private val progress: RunProgress,
	private val datasets: DatasetRepository,
	private val sessions: SparkSessions,
	private val induction: StoredInduction,
	private val going: GoingRuns,
	private val jobs: StorageJobs,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/**
	 * Executes [run], which is RUNNING and among the [GoingRuns], in the calling thread until it has SUCCEEDED, FAILED or
	 * was stopped (CANCELLED). Only a run that has SUCCEEDED leaves rules behind; what goes wrong is logged. Throws only
	 * when the outcome cannot be stored: then the run stays RUNNING, to be [abandoned][abandon] later.
	 */
	fun execute(run: Run) {
		finish(run)
		ended(run)
	}

	/** Fails a RUNNING run that nobody executes: a stopped app left it, or its end could not be stored. */
	fun abandon(run: Run) {
		sessions.release(run)
		progress.ended(run.id, RunStatus.FAILED, INTERRUPTED)
		ended(run)
	}

	/** While the run was going its dataset's deletion could only wait. */
	private fun ended(run: Run) {
		if (datasets.find(run.owner, run.dataset)?.status == DatasetStatus.DELETING) jobs.submit(run.dataset)
	}

	@Suppress("TooGenericExceptionCaught") // whatever Spark or the database throws, the run must not stay RUNNING
	private fun finish(run: Run) {
		try {
			val statistics = induce(run)
			val stored = progress.storedRules(run.id)
			val induced = statistics.sumOf { it.rules }
			// Spark writes a partition twice when its task is retried after the commit
			check(stored == induced) { "$stored rules are stored, $induced were induced" }
			going.check(run.id)
			progress.succeeded(run.id, statistics)
		} catch (e: Exception) {
			if (going.isStopped(run.id)) {
				// whatever was thrown, it came of stopping
				log.info("Run {} was stopped", run.id.value)
				progress.ended(run.id, RunStatus.CANCELLED, null)
			} else {
				log.error("Run {} failed", run.id.value, e)
				progress.ended(run.id, RunStatus.FAILED, INTERNAL)
			}
		}
	}

	/** The session is closed before anything else happens to the run, so that no task goes on writing its rules. */
	private fun induce(run: Run): List<RunStatistics> {
		val dataset = checkNotNull(datasets.find(run.owner, run.dataset)) { "dataset ${run.dataset.value} is gone" }
		val session = sessions.open(run) { going.isWorking(run.id) }
		going.opened(run, session)
		val listener =
			RoundListener { round, _ ->
				going.check(run.id)
				progress.round(run.id, round)
			}
		return try {
			induction.induce(session, run, dataset, listener) { going.check(run.id) }
		} finally {
			going.closing(run)
			sessions.close(run, session)
		}
	}

	private companion object {
		/** [Run.errorCode] of a failure whose cause is only in the log. */
		const val INTERNAL = "internal"

		/** [Run.errorCode] of a run that was going when the app stopped or lost its database. */
		const val INTERRUPTED = "interrupted"
	}
}
