package org.kduda.greedy.app.datasets

import me.desair.tus.server.TusFileUploadService
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** Removes the uploads nobody continued in time, with their datasets. */
@Component
class UploadExpiry(
	private val tus: TusFileUploadService,
	private val parts: UploadParts,
	private val progress: DatasetProgress,
) {
	@Scheduled(initialDelayString = HOURLY, fixedDelayString = HOURLY)
	fun expire() {
		tus.cleanup()
		progress
			.unfinished()
			.filter { it.status == DatasetStatus.UPLOADING && it.uploadId?.let(parts::state) == null }
			.forEach { progress.deleteUploading(it.id) }
	}

	private companion object {
		const val HOURLY = "PT1H"
	}
}
