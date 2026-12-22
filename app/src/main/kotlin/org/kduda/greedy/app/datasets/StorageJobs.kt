package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.domain.DatasetId
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * The background work on datasets: a job does what the dataset's status asks for next, so it can be started at any time
 * and as often as anyone likes. A dataset has at most one job at a time, which holds because one process runs the app.
 */
@Component
class StorageJobs(
	@param:Qualifier(TusConfiguration.STORAGE_EXECUTOR) private val executor: TaskExecutor,
	private val parts: UploadParts,
	private val progress: DatasetProgress,
	private val store: DatasetStore,
	private val ingestion: Ingestion,
	private val deletion: DeletionJob,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/** The datasets that have a job, and whether they were submitted again since it last looked at their status. */
	private val submitted = ConcurrentHashMap<DatasetId, Boolean>()

	/** Stores the complete upload of dataset [id], prepares its rows or deletes it, whatever its status asks for. */
	fun submit(id: DatasetId) {
		if (submitted.put(id, true) == null) executor.execute { work(id) }
	}

	/** Takes up everything the previous process left unfinished. Before the server accepts requests. */
	fun recover() = progress.unfinished().forEach { submit(it.id) }

	/**
	 * Takes up what a failure left unfinished while the app went on, such as a lost database connection. Not a dataset
	 * without an upload: that is being stored by the thread that made it.
	 */
	@Scheduled(initialDelayString = RECHECK, fixedDelayString = RECHECK)
	fun recheck() =
		progress
			.unfinished()
			.filter { it.uploadId != null || it.status == DatasetStatus.DELETING }
			.forEach { submit(it.id) }

	private fun work(id: DatasetId) {
		do {
			submitted[id] = false
			step(id)
		} while (!submitted.remove(id, false))
	}

	@Suppress("TooGenericExceptionCaught") // whatever goes wrong, the dataset keeps its status and is taken up again
	private fun step(id: DatasetId) {
		try {
			val dataset = progress.unfinished(id) ?: return
			when (dataset.status) {
				DatasetStatus.DELETING -> deletion.run(id)

				DatasetStatus.PREPARING -> ingestion.prepare(id)

				DatasetStatus.STORING -> storeAndPrepare(dataset)

				// complete, but its status does not say so; the client has nothing more to send
				else -> if (isComplete(dataset) && progress.uploaded(id)) storeAndPrepare(dataset)
			}
		} catch (e: Exception) {
			log.error("The work on dataset {} failed and is tried again later", id.value, e)
		}
	}

	private fun isComplete(dataset: UnfinishedDataset) = dataset.uploadId?.let(parts::state)?.isComplete == true

	private fun storeAndPrepare(dataset: UnfinishedDataset) {
		if (stored(dataset)) ingestion.prepare(dataset.id)
	}

	/** Moves the parts of a dataset in STORING into its original; false when that failed, and the dataset with it. */
	@Suppress("TooGenericExceptionCaught") // whatever goes wrong must end in FAILED, not in STORING for ever
	private fun stored(dataset: UnfinishedDataset): Boolean {
		val problem =
			try {
				val input = dataset.uploadId?.let(parts::open)
				input?.use { store.storeOriginal(dataset.id, it) }
				if (input == null) UPLOAD_LOST else null
			} catch (e: Exception) {
				log.error("The upload of dataset {} could not be stored", dataset.id.value, e)
				Ingestion.INTERNAL
			}
		// throws when the database is away: the parts stay, and the next job stores them
		if (problem != null) progress.failed(dataset.id, problem, emptyList())
		dataset.uploadId?.let(::discard)
		return problem == null
	}

	@Suppress("TooGenericExceptionCaught") // the file is stored or refused already, and UploadExpiry removes what stays
	private fun discard(uploadId: String) =
		try {
			parts.delete(uploadId)
		} catch (e: Exception) {
			log.warn("The parts of upload {} could not be deleted yet", uploadId, e)
		}

	private companion object {
		const val RECHECK = "\${greedy.storage.recheck}"

		/** [Dataset.errorCode] of an upload whose bytes are gone from the disk before they were stored. */
		const val UPLOAD_LOST = "upload-lost"
	}
}
