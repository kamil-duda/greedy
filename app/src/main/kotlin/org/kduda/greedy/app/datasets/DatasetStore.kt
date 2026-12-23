package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionOperations
import java.io.InputStream

/** Uploaded files: each a row in `datasets`, with its original in a large object. */
@Service
class DatasetStore(
	private val datasets: DatasetRepository,
	private val progress: DatasetProgress,
	private val largeObjects: LargeObjects,
	private val ingestion: Ingestion,
	private val transactions: TransactionOperations,
) {
	/** A new dataset of [owner]: UPLOADING while tus upload [uploadId] runs, STORING when there is none. */
	fun create(
		owner: OwnerId,
		name: String,
		sizeBytes: Long,
		uploadId: String?,
	): DatasetId {
		val status = if (uploadId == null) DatasetStatus.STORING else DatasetStatus.UPLOADING
		return datasets.insert(owner, name, sizeBytes, status, uploadId).id
	}

	/**
	 * Stores [input] as the original of a dataset in STORING, which becomes PREPARING in the same transaction. In any
	 * other status nothing is kept, so a dataset never has two originals.
	 */
	fun storeOriginal(
		id: DatasetId,
		input: InputStream,
	) {
		transactions.executeWithoutResult { status ->
			val stored = largeObjects.create(input)
			if (!progress.stored(id, stored.oid, stored.sizeBytes)) status.setRollbackOnly()
		}
	}

	/** Dataset [id], or null when it does not exist or is not [owner]'s. */
	fun find(
		owner: OwnerId,
		id: DatasetId,
	): Dataset? = datasets.find(owner, id)

	/** The file as uploaded, to be closed by the caller, or null when it is not stored or not [owner]'s. */
	fun openOriginal(
		owner: OwnerId,
		id: DatasetId,
	): InputStream? = datasets.original(owner, id)?.let(largeObjects::open)

	/** Stores and prepares [input] in the calling thread, without a resumable upload. */
	fun store(
		owner: OwnerId,
		name: String,
		input: InputStream,
	): DatasetId {
		val id = create(owner, name, sizeBytes = 0, uploadId = null)
		storeOriginal(id, input)
		ingestion.prepare(id)
		return id
	}
}
