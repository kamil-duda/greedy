package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.DatasetId
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionOperations

/** Prepares a stored upload for searching: reads its original, checks every row and copies the rows in. */
@Service
class Ingestion(
	private val progress: DatasetProgress,
	private val largeObjects: LargeObjects,
	private val rows: RowCopy,
	private val transactions: TransactionOperations,
	private val events: ApplicationEventPublisher,
	properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val headerLimit = Math.toIntExact(properties.uploads.headerLimit.toBytes())

	/**
	 * Takes dataset [id] from PREPARING to READY, its rows and the status change in one transaction, or to FAILED with
	 * the problem of the file, or `internal` for anything else. Does nothing in any other status. [DatasetReady] tells
	 * the others.
	 */
	fun prepare(id: DatasetId) {
		if (prepared(id)) events.publishEvent(DatasetReady(id))
	}

	@Suppress("TooGenericExceptionCaught") // whatever goes wrong must end in FAILED, not in PREPARING for ever
	private fun prepared(id: DatasetId): Boolean {
		try {
			val oid = progress.originalToPrepare(id)
			val ready =
				oid != null && transactions.execute { status -> load(id, oid).also { if (!it) status.setRollbackOnly() } }
			if (ready) rows.analyze()
			return ready
		} catch (e: UploadRejected) {
			log.info("Dataset {} is refused: {}", id.value, e.problem.code)
			progress.failed(id, e.problem.code, e.problem.args)
		} catch (e: Exception) {
			// after the transaction this changes nothing: a READY dataset stays READY
			log.error("Dataset {} could not be prepared", id.value, e)
			progress.failed(id, INTERNAL, emptyList())
		}
		return false
	}

	/** False when the dataset left PREPARING meanwhile, for example because it is being deleted. */
	private fun load(
		id: DatasetId,
		oid: Long,
	): Boolean =
		largeObjects.open(oid).use { original ->
			val table = UploadReader.open(original, headerLimit)
			val kinds = ColumnKinds(table.columns)
			val count = rows.copy(id, table.rows().onEach { kinds.add(it.values) })
			progress.ready(id, table.columns, kinds, count)
		}

	companion object {
		/** [Dataset.errorCode] of a failure that is not the file's fault; its details are in the log only. */
		const val INTERNAL = "internal"
	}
}
