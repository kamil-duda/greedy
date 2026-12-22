package org.kduda.greedy.app.datasets

import me.desair.tus.server.TusFileUploadService
import org.kduda.greedy.app.domain.DatasetId
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** The background work on progress. Every job can be started again: its status changes are conditional. */
@Component
class StorageJobs(
	@param:Qualifier(TusConfiguration.STORAGE_EXECUTOR) private val executor: TaskExecutor,
	private val tus: TusFileUploadService,
	private val parts: UploadParts,
	private val progress: DatasetProgress,
	private val store: DatasetStore,
	private val ingestion: Ingestion,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/** Stores the complete upload of a dataset in STORING, drops its parts and prepares its rows. */
	fun handOver(id: DatasetId) = executor.execute { if (moved(id)) ingestion.prepare(id) }

	/** Resumes what the previous process left unfinished. */
	@EventListener(ApplicationReadyEvent::class)
	fun recover() {
		for (dataset in progress.unfinished()) {
			when (dataset.status) {
				DatasetStatus.STORING -> handOver(dataset.id)

				DatasetStatus.PREPARING -> executor.execute { ingestion.prepare(dataset.id) }

				// complete, but stopped before its status said so; the client has nothing more to send
				else -> if (state(dataset)?.isComplete == true && progress.uploaded(dataset.id)) handOver(dataset.id)
			}
		}
	}

	/** Removes the uploads nobody continued in time, with their progress. */
	@Scheduled(initialDelayString = HOURLY, fixedDelayString = HOURLY)
	fun expire() {
		tus.cleanup()
		progress
			.unfinished()
			.filter { it.status == DatasetStatus.UPLOADING && state(it) == null }
			.forEach { progress.deleteUploading(it.id) }
	}

	private fun state(dataset: UnfinishedDataset): UploadState? = dataset.uploadId?.let(parts::state)

	@Suppress("TooGenericExceptionCaught") // whatever goes wrong must end in FAILED, not in STORING for ever
	private fun moved(id: DatasetId): Boolean =
		try {
			val uploadId = progress.uploadId(id)
			val input = uploadId?.let(parts::open)
			if (input == null) {
				progress.failed(id, UPLOAD_LOST, emptyList())
				false
			} else {
				input.use { store.storeOriginal(id, it) }
				parts.delete(uploadId)
				true
			}
		} catch (e: Exception) {
			log.error("The upload of dataset {} could not be stored", id.value, e)
			progress.failed(id, Ingestion.INTERNAL, emptyList())
			false
		}

	private companion object {
		const val HOURLY = "PT1H"

		/** [Dataset.errorCode] of an upload whose bytes are gone from the disk before they were stored. */
		const val UPLOAD_LOST = "upload-lost"
	}
}
