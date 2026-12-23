package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional

/**
 * What belongs to a dataset in DELETING, for the background job: no owner is checked here. Every step may be repeated
 * after an interruption.
 */
@Repository
@CoveredByIntegrationTests
class DeletionRepository(
	private val jdbc: JdbcTemplate,
) {
	fun cancelQueuedRuns(id: DatasetId) {
		jdbc.update(
			"update runs set status = 'CANCELLED', finished_at = now() where dataset_id = ? and status = 'QUEUED'",
			id.value,
		)
	}

	fun hasRunningRun(id: DatasetId): Boolean =
		jdbc.queryForObject(
			"select exists (select from runs where dataset_id = ? and status = 'RUNNING')",
			Boolean::class.java,
			id.value,
		) == true

	fun runs(id: DatasetId): List<RunId> =
		jdbc.query("select id from runs where dataset_id = ? order by id", { row, _ -> RunId(row.getLong(1)) }, id.value)

	/** A run with its rules and statistics. */
	@Transactional
	fun deleteRun(run: RunId) {
		jdbc.update("delete from rules where run_id = ?", run.value)
		jdbc.update("delete from run_statistics where run_id = ?", run.value)
		jdbc.update("delete from runs where id = ?", run.value)
	}

	/** The first and last row number still there, or null when there are no rows. */
	fun rowNumbers(id: DatasetId): LongRange? =
		jdbc
			.query(
				"select min(row_no), max(row_no) from dataset_rows where dataset_id = ? having count(*) > 0",
				{ row, _ -> row.getLong(1)..row.getLong(2) },
				id.value,
			).singleOrNull()

	/** The rows numbered from [from] up to, not including, [until]. */
	fun deleteRows(
		id: DatasetId,
		from: Long,
		until: Long,
	) {
		jdbc.update(
			"delete from dataset_rows where dataset_id = ? and row_no >= ? and row_no < ?",
			id.value,
			from,
			until,
		)
	}

	fun uploadId(id: DatasetId): String? =
		jdbc.query("select upload_id from datasets where id = ?", { row, _ -> row.getString(1) }, id.value).singleOrNull()

	/**
	 * The original and the dataset itself, in one transaction, so that no large object is left without its dataset.
	 * Returns whose it was, or null when it was gone already.
	 */
	@Transactional
	fun deleteDataset(id: DatasetId): OwnerId? {
		jdbc.query(
			// Locked first: when two jobs delete the same dataset, the second finds no row and unlinks nothing
			"with dataset as materialized (select original_oid from datasets " +
				"where id = ? and status = 'DELETING' and original_oid is not null for update) " +
				"select lo_unlink(original_oid) from dataset",
			{ row, _ -> row.getInt(1) },
			id.value,
		)
		return jdbc
			.query(
				"delete from datasets where id = ? and status = 'DELETING' returning owner_id",
				{ row, _ -> OwnerId(row.getLong(1)) },
				id.value,
			).singleOrNull()
	}
}
