package org.kduda.greedy.app.runs

import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.OwnerLocks
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.stereotype.Service

/** What users ask of the queue. */
@Service
class RunRequests(
	private val runs: RunRepository,
	private val datasets: DatasetRepository,
	private val queue: RunQueue,
	private val locks: OwnerLocks,
	properties: GreedyProperties,
) {
	private val limit = properties.limits.waitingSearchesPerUser

	/**
	 * A new run on [owner]'s [dataset]. It starts when it is its turn and the dataset is READY.
	 *
	 * @throws NotFound when [owner] has no such dataset, or it is being deleted
	 * @throws NotReady when the dataset was refused
	 * @throws LimitReached when too many of the owner's runs wait already
	 */
	fun submit(
		owner: OwnerId,
		dataset: DatasetId,
		mode: Mode,
		heuristic: Heuristic,
	): NewRun {
		val run =
			locks.withLock(owner) {
				if (runs.waiting(owner) >= limit) throw LimitReached(Limit.WAITING_SEARCHES, "$limit")
				runs.create(owner, dataset, mode, heuristic)
			}
		if (run == null) throw if (datasets.find(owner, dataset)?.status == DatasetStatus.FAILED) NotReady() else NotFound()
		queue.dispatch()
		return run
	}

	/**
	 * Stops a run that waits or is going, for which it may take some seconds. It ends without rules, unless it was
	 * complete first. One that has ended stays as it is.
	 *
	 * @throws NotFound when [owner] has no such run
	 */
	fun stop(
		owner: OwnerId,
		id: RunId,
	) = queue.stop((runs.find(owner, id) ?: throw NotFound()).id)
}
