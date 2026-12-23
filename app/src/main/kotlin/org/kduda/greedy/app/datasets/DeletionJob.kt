package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.DatasetId
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component

/** Deletes everything that belongs to a dataset in DELETING, in steps that may be repeated. */
@Component
class DeletionJob(
	private val content: DeletionRepository,
	private val parts: UploadParts,
	private val events: ApplicationEventPublisher,
	properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val batch = properties.storage.deleteBatchRows.toLong()

	/**
	 * Deletes dataset [id] in the calling thread. While one of its runs is going nothing is deleted: Spark may still
	 * commit rules of that run. Whoever ends the run submits the dataset again.
	 */
	fun run(id: DatasetId) {
		content.cancelQueuedRuns(id)
		if (content.hasRunningRun(id)) {
			log.info("Dataset {} is deleted once its run has ended", id.value)
		} else {
			delete(id)
		}
	}

	private fun delete(id: DatasetId) {
		content.runs(id).forEach(content::deleteRun)
		content.rowNumbers(id)?.let { rows ->
			for (from in rows step batch) content.deleteRows(id, from, from + batch)
		}
		content.uploadId(id)?.let(parts::delete)
		content.deleteDataset(id)?.let { events.publishEvent(DatasetDeleted(it)) }
	}
}
