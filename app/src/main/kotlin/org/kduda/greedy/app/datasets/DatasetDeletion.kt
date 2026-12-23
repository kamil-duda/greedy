package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service

/** Deletes datasets in the background: millions of rows are too much for a user's request. */
@Service
class DatasetDeletion(
	private val datasets: DatasetRepository,
	private val jobs: StorageJobs,
	private val events: ApplicationEventPublisher,
) {
	/** Marks [owner]'s dataset as DELETING and submits it; false when there is no such dataset of theirs. */
	fun request(
		owner: OwnerId,
		id: DatasetId,
	): Boolean {
		if (datasets.markDeleting(owner, id) == null) return false
		start(id)
		return true
	}

	/** The same for everything [owner] has. May be repeated. */
	fun requestAll(owner: OwnerId) = datasets.markAllDeleting(owner).forEach(::start)

	private fun start(id: DatasetId) {
		events.publishEvent(DatasetDeleting(id))
		jobs.submit(id)
	}
}
