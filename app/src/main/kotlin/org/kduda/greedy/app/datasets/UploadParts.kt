package org.kduda.greedy.app.datasets

import me.desair.tus.server.upload.UploadId
import me.desair.tus.server.upload.UploadStorageService
import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.stereotype.Component
import java.io.InputStream

/** What tus knows about an upload. [length] is null while the client has not said it. */
data class UploadState(
	/** The `filename` the client sent, or null. */
	val fileName: String?,
	val length: Long?,
	val offset: Long,
) {
	val isComplete: Boolean get() = length == offset
}

/** The bytes of uploads on the local disk, by upload id, for the app itself: only [find] checks the owner. */
@Component
@CoveredByIntegrationTests
class UploadParts(
	private val storage: UploadStorageService,
) {
	/** The id of [owner]'s upload at [uri] as tus reads it, which takes more than one spelling, or null. */
	fun find(
		uri: String,
		owner: OwnerId,
	): String? = storage.getUploadInfo(uri, owner.value.toString())?.id?.toString()

	fun state(uploadId: String): UploadState? =
		storage.getUploadInfo(UploadId(uploadId))?.let { UploadState(it.metadata["filename"], it.length, it.offset) }

	/** The first [limit] bytes, or all there are. */
	fun prefix(
		uploadId: String,
		limit: Int,
	): ByteArray = storage.getUploadedBytes(UploadId(uploadId)).use { it.readNBytes(limit) }

	/** The bytes of a complete upload, or null when it is gone. */
	fun open(uploadId: String): InputStream? =
		if (state(uploadId)?.isComplete == true) storage.getUploadedBytes(UploadId(uploadId)) else null

	fun delete(uploadId: String) {
		storage.getUploadInfo(UploadId(uploadId))?.let(storage::terminateUpload)
	}
}
