package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.DatasetId
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionOperations

/** Prepares a stored upload for searching: reads its original, checks every row and copies the rows in. */
@Service
class Ingestion(
	private val datasets: DatasetRepository,
	private val largeObjects: LargeObjects,
	private val rows: RowCopy,
	private val transactions: TransactionOperations,
	properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val headerLimit = Math.toIntExact(properties.uploads.headerLimit.toBytes())

	/**
	 * Takes dataset [id] from PREPARING to READY, its rows and the status change in one transaction, or to FAILED with
	 * the problem of the file, or `internal` for anything else. Does nothing in any other status.
	 */
	@Suppress("TooGenericExceptionCaught") // whatever goes wrong must end in FAILED, not in PREPARING for ever
	fun prepare(id: DatasetId) {
		try {
			val oid = datasets.originalToPrepare(id) ?: return
			transactions.executeWithoutResult { status -> if (!load(id, oid)) status.setRollbackOnly() }
			rows.analyze()
		} catch (e: UploadRejected) {
			log.info("Dataset {} is refused: {}", id.value, e.problem.code)
			datasets.failed(id, e.problem.code, e.problem.args)
		} catch (e: Exception) {
			// after the transaction this changes nothing: a READY dataset stays READY
			log.error("Dataset {} could not be prepared", id.value, e)
			datasets.failed(id, INTERNAL, emptyList())
		}
	}

	/** False when the dataset left PREPARING meanwhile, for example because it is being deleted. */
	private fun load(
		id: DatasetId,
		oid: Long,
	): Boolean =
		largeObjects.open(oid).use { original ->
			val table = UploadReader.open(original, headerLimit)
			val count = rows.copy(id, table.rows())
			datasets.ready(id, table.columns, count)
		}

	companion object {
		/** [Dataset.errorCode] of a failure that is not the file's fault; its details are in the log only. */
		const val INTERNAL = "internal"
	}
}
