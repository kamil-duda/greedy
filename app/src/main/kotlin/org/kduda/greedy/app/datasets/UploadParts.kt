package org.kduda.greedy.app.datasets

import me.desair.tus.server.upload.UploadId
import me.desair.tus.server.upload.UploadStorageService
import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.OwnerId
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.util.FileSystemUtils
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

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
	properties: GreedyProperties,
) {
	/** Where tus's `DiskStorageService` keeps the uploads, each in a directory named by its id. */
	private val directory: Path = properties.uploads.directory.resolve("uploads")
	private val expiration = properties.uploads.expiration

	/** The most a header row may take. */
	val headerLimit: Int = Math.toIntExact(properties.uploads.headerLimit.toBytes())
	private val log = LoggerFactory.getLogger(javaClass)

	/** The id of [owner]'s upload at [uri] as tus reads it, which takes more than one spelling, or null. */
	fun find(
		uri: String,
		owner: OwnerId,
	): String? = storage.getUploadInfo(uri, owner.value.toString())?.id?.toString()

	/** The ids of the complete uploads. */
	fun complete(): Set<String> = all().filter { readable(it)?.isComplete == true }.toSet()

	fun state(uploadId: String): UploadState? =
		storage.getUploadInfo(UploadId(uploadId))?.let { UploadState(it.metadata["filename"], it.length, it.offset) }

	/** Whether anything of the upload is on the disk, readable or not. */
	fun exists(uploadId: String): Boolean = Files.exists(directory.resolve(uploadId))

	/**
	 * Deletes what is left of uploads whose state cannot be read, such as after a power cut, once nothing in them has
	 * changed for as long as an upload may take. tus leaves them alone.
	 */
	fun deleteUnreadable() {
		val limit = Instant.now().minus(expiration)
		for (id in all().filter { readable(it) == null }) {
			val files = Files.walk(directory.resolve(id)).use { it.toList() }
			if (files.all { Files.getLastModifiedTime(it).toInstant() < limit }) delete(id)
		}
	}

	/** The first [headerLimit] bytes, or all there are. */
	fun header(uploadId: String): ByteArray =
		storage.getUploadedBytes(UploadId(uploadId)).use { it.readNBytes(headerLimit) }

	/** The bytes of a complete upload, or null when it is gone. */
	fun open(uploadId: String): InputStream? =
		if (state(uploadId)?.isComplete == true) storage.getUploadedBytes(UploadId(uploadId)) else null

	fun delete(uploadId: String) {
		if (readable(uploadId) == null) {
			FileSystemUtils.deleteRecursively(directory.resolve(uploadId))
		} else {
			storage.getUploadInfo(UploadId(uploadId))?.let(storage::terminateUpload)
		}
	}

	private fun all(): List<String> =
		if (Files.notExists(directory)) {
			emptyList()
		} else {
			Files.list(directory).use { entries -> entries.map { it.fileName.toString() }.toList() }
		}

	/** The state of an upload, or null when there is none that tus can read. */
	@Suppress("TooGenericExceptionCaught") // whatever the bytes of a broken state make of its deserialization
	private fun readable(uploadId: String): UploadState? =
		try {
			state(uploadId)
		} catch (e: Exception) {
			log.warn("The state of upload {} cannot be read", uploadId, e)
			null
		}
}
