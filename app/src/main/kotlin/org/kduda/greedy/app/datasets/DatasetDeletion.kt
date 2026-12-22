package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.TaskExecutor
import org.springframework.dao.DataAccessException
import org.springframework.stereotype.Service

/** Deletes datasets in the background: millions of rows are too much for a user's request. */
@Service
class DatasetDeletion(
	@param:Qualifier(TusConfiguration.STORAGE_EXECUTOR) private val executor: TaskExecutor,
	private val datasets: DatasetRepository,
	private val content: DeletionRepository,
	private val parts: UploadParts,
	properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val batch = properties.storage.deleteBatchRows.toLong()

	/** Marks [owner]'s dataset as DELETING and starts the job; false when there is no such dataset of theirs. */
	fun request(
		owner: OwnerId,
		id: DatasetId,
	): Boolean {
		val before = datasets.markDeleting(owner, id) ?: return false
		if (before != DatasetStatus.DELETING) submit(id)
		return true
	}

	/**
	 * Starts the job of a dataset in DELETING. While one of its runs is going the job deletes nothing: Spark may still
	 * commit rules of that run. Whoever ends the run submits the job again.
	 */
	fun submit(id: DatasetId) =
		executor.execute {
			try {
				content.cancelQueuedRuns(id)
				if (content.hasRunningRun(id)) {
					log.info("Dataset {} is deleted once its run has ended", id.value)
				} else {
					delete(id)
				}
			} catch (e: DataAccessException) {
				log.error("Dataset {} could not be deleted; the next start of the app tries again", id.value, e)
			}
		}

	private fun delete(id: DatasetId) {
		content.runs(id).forEach(content::deleteRun)
		content.rowNumbers(id)?.let { rows ->
			for (from in rows step batch) content.deleteRows(id, from, from + batch)
		}
		content.uploadId(id)?.let(parts::delete)
		content.deleteDataset(id)
	}
}
