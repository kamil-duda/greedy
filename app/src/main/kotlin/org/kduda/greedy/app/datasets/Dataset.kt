package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import java.nio.charset.Charset
import java.time.Instant
import java.util.UUID

/** Where an upload is on its way to being usable (`datasets.status`). */
enum class DatasetStatus {
	/** Its parts are arriving. */
	UPLOADING,

	/** Complete on disk, being written into a large object. */
	STORING,

	/** Its original is stored; its rows are being read into `dataset_rows`. */
	PREPARING,

	/** Rules can be searched in it. */
	READY,

	/** Refused or lost; [Dataset.errorCode] says why. */
	FAILED,

	/** Being deleted in the background. */
	DELETING,
}

/**
 * An uploaded file. [columns] and [rowCount] are known once it is READY, and so is what [ColumnKinds] found: per column
 * the digits after the point of its numbers or null for text, and a character set for its letters. Both are null for a
 * file that was read in before they were kept.
 */
data class Dataset(
	val id: DatasetId,
	/** Stands for it in addresses: ids are numbered for all users together. */
	val key: UUID,
	val owner: OwnerId,
	/** The file's name as uploaded: display text, never a path. */
	val name: String,
	val status: DatasetStatus,
	val sizeBytes: Long,
	val columns: List<String>?,
	val columnDigits: List<Int?>?,
	val charset: Charset?,
	val rowCount: Long?,
	/** The code of the [UploadProblem] that refused the file, or one of the app's own such as `internal`. */
	val errorCode: String?,
	val errorArgs: List<String>,
	val uploadedAt: Instant,
)
