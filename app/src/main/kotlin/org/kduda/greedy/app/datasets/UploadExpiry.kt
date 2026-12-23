package org.kduda.greedy.app.datasets

import me.desair.tus.server.TusFileUploadService
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** Removes the uploads nobody continued in time, with their datasets, and the parts nobody needs any more. */
@Component
class UploadExpiry(
	private val tus: TusFileUploadService,
	private val parts: UploadParts,
	private val progress: DatasetProgress,
) {
	@Scheduled(initialDelayString = HOURLY, fixedDelayString = HOURLY)
	fun expire() {
		tus.cleanup()
		parts.deleteUnreadable()
		progress
			.unfinished()
			.filter { it.status == DatasetStatus.UPLOADING && it.uploadId?.let(parts::exists) != true }
			.forEach { progress.deleteUploading(it.id) }
		sweep()
	}

	/**
	 * Complete uploads are none of tus's business any more. They are deleted once stored or refused; what is still there
	 * is left from a stop or a failure in between. Listed before the datasets are read: an upload that completes
	 * meanwhile is not in the list.
	 */
	private fun sweep() {
		val complete = parts.complete()
		val waiting =
			progress
				.unfinished()
				.filter { it.status == DatasetStatus.UPLOADING || it.status == DatasetStatus.STORING }
				.mapNotNull { it.uploadId }
				.toSet()
		(complete - waiting).forEach(parts::delete)
	}

	private companion object {
		const val HOURLY = "PT1H"
	}
}
