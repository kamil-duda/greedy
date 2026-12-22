package org.kduda.greedy.app.runs

import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Service

/** Runs heuristics on stored datasets. */
@Service
class RunExecutor(
	private val runs: RunRepository,
	private val datasets: DatasetRepository,
	private val sessions: SparkSessions,
	private val induction: StoredInduction,
	private val deletion: DatasetDeletion,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/**
	 * A new run in QUEUED on [owner]'s [dataset].
	 *
	 * @throws NotFound when [owner] has no such dataset
	 * @throws NotReady when it is not READY
	 */
	fun create(
		owner: OwnerId,
		dataset: DatasetId,
		mode: Mode,
		heuristic: Heuristic,
	): RunId {
		val created = runs.create(owner, dataset, mode, heuristic)
		return created ?: throw if (datasets.find(owner, dataset) == null) NotFound() else NotReady()
	}

	/**
	 * Executes [owner]'s run [id] in the calling thread, until it has SUCCEEDED or FAILED. What goes wrong is logged and
	 * leaves no rules behind.
	 *
	 * @throws NotFound when [owner] has no such run
	 * @throws NotReady when it is not QUEUED any more, or its dataset is not READY
	 */
	fun execute(
		owner: OwnerId,
		id: RunId,
	) {
		val run = runs.find(owner, id) ?: throw NotFound()
		if (!runs.start(id)) throw NotReady()
		finish(run)
		// While the run was going its dataset's deletion could only wait
		if (datasets.find(owner, run.dataset)?.status == DatasetStatus.DELETING) deletion.submit(run.dataset)
	}

	/** Fails the runs a stopped app left RUNNING. Before the deletions resume, because those wait for such runs. */
	@EventListener(ApplicationReadyEvent::class)
	@Order(Ordered.HIGHEST_PRECEDENCE)
	fun recover() {
		for (run in runs.running()) {
			sessions.release(run)
			fail(run, INTERRUPTED)
		}
	}

	@Suppress("TooGenericExceptionCaught") // whatever Spark or the database throws, the run must not stay RUNNING
	private fun finish(run: Run) {
		try {
			val statistics = induce(run)
			val stored = runs.storedRules(run.id)
			val induced = statistics.sumOf { it.rules }
			// Spark writes a partition twice when its task is retried after the commit
			check(stored == induced) { "$stored rules are stored, $induced were induced" }
			runs.succeeded(run.id, statistics)
		} catch (e: Exception) {
			log.error("Run {} failed", run.id.value, e)
			fail(run, INTERNAL)
		}
	}

	/** The session is closed before anything else happens to the run, so that no task goes on writing its rules. */
	private fun induce(run: Run): List<RunStatistics> {
		val dataset = checkNotNull(datasets.find(run.owner, run.dataset)) { "dataset ${run.dataset.value} is gone" }
		val session = sessions.open(run)
		return try {
			induction.induce(session, run, dataset)
		} finally {
			sessions.close(run, session)
		}
	}

	private fun fail(
		run: Run,
		code: String,
	) {
		runs.discard(run.id)
		runs.failed(run.id, code)
	}

	private companion object {
		/** [Run.errorCode] of a failure whose cause is only in the log. */
		const val INTERNAL = "internal"

		/** [Run.errorCode] of a run that was going when the app stopped. */
		const val INTERRUPTED = "interrupted"
	}
}
