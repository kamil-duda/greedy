package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.DatasetId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet

/** A dataset on its way to READY, or being deleted. */
data class UnfinishedDataset(
	val id: DatasetId,
	val status: DatasetStatus,
	val uploadId: String?,
)

/** An upload as it is kept: in large object [oid]. */
data class StoredOriginal(
	val oid: Long,
	val format: SourceFormat,
)

/**
 * The status of datasets, for the app itself: no owner is checked here, so an id must come from [DatasetRepository] or
 * from this class. Every change is conditional on the status before it and says whether it happened.
 */
@Repository
@CoveredByIntegrationTests
class DatasetProgress(
	private val jdbc: JdbcTemplate,
) {
	/** The original of a dataset in PREPARING, for the background job, or null in any other status. */
	fun originalToPrepare(id: DatasetId): StoredOriginal? =
		jdbc
			.query(
				"select original_oid, source_format from datasets " +
					"where id = ? and status = 'PREPARING' and original_oid is not null",
				{ row, _ ->
					StoredOriginal(row.getLong("original_oid"), SourceFormat.valueOf(row.getString("source_format").uppercase()))
				},
				id.value,
			).singleOrNull()

	/** Every dataset, of any owner, on its way to READY or being deleted, oldest first. */
	fun unfinished(): List<UnfinishedDataset> = jdbc.query("$UNFINISHED order by id", ::unfinishedDataset)

	/** Dataset [id], or null when it is READY, FAILED or gone. */
	fun unfinished(id: DatasetId): UnfinishedDataset? =
		jdbc.query("$UNFINISHED and id = ?", ::unfinishedDataset, id.value).singleOrNull()

	/** UPLOADING to STORING. */
	fun uploaded(id: DatasetId): Boolean =
		jdbc.update("update datasets set status = 'STORING' where id = ? and status = 'UPLOADING'", id.value) == 1

	/** STORING to PREPARING, with the original now in large object [oid]. */
	fun stored(
		id: DatasetId,
		oid: Long,
		sizeBytes: Long,
	): Boolean =
		jdbc.update(
			"update datasets set status = 'PREPARING', original_oid = ?, size_bytes = ? where id = ? and status = 'STORING'",
			oid,
			sizeBytes,
			id.value,
		) == 1

	/** PREPARING to READY, with what the file holds. */
	fun ready(
		id: DatasetId,
		columns: List<String>,
		kinds: ColumnKinds,
		rowCount: Long,
	): Boolean =
		jdbc.update(
			"update datasets set status = 'READY', columns = ?, column_digits = ?, charset = ?, row_count = ? " +
				"where id = ? and status = 'PREPARING'",
			columns.toTypedArray(),
			kinds.digits.map { it ?: TEXT }.toTypedArray(),
			kinds.charset.name(),
			rowCount,
			id.value,
		) == 1

	/** To FAILED from any status before READY. The runs that wait for the dataset are called off with its problem. */
	@Transactional
	fun failed(
		id: DatasetId,
		code: String,
		args: List<String>,
	): Boolean {
		val failed =
			jdbc.update(
				"update datasets set status = 'FAILED', error_code = ?, error_args = ? " +
					"where id = ? and status in ('UPLOADING', 'STORING', 'PREPARING')",
				code,
				args.toTypedArray(),
				id.value,
			) == 1
		if (failed) {
			jdbc.update(
				"update runs set status = 'CANCELLED', error_code = ?, finished_at = now() " +
					"where dataset_id = ? and status = 'QUEUED'",
				code,
				id.value,
			)
		}
		return failed
	}

	/** Removes a dataset whose upload was given up, with the runs that wait for it. */
	@Transactional
	fun deleteUploading(id: DatasetId): Boolean {
		// locked first: a run that is being created is seen here, or finds no dataset
		val uploading = "select id from datasets where id = ? and status = 'UPLOADING' for update"
		if (jdbc.queryForList(uploading, id.value).isEmpty()) return false
		jdbc.update("delete from runs where dataset_id = ?", id.value)
		return jdbc.update("delete from datasets where id = ?", id.value) == 1
	}

	@Suppress("UnusedParameter") // the shape of a RowMapper
	private fun unfinishedDataset(
		row: ResultSet,
		number: Int,
	) = UnfinishedDataset(
		DatasetId(row.getLong("id")),
		DatasetStatus.valueOf(row.getString("status")),
		row.getString("upload_id"),
	)

	private companion object {
		/** In `column_digits`, a column that is not of numbers. */
		const val TEXT = -1
		const val UNFINISHED =
			"select id, status, upload_id from datasets where status in ('UPLOADING', 'STORING', 'PREPARING', 'DELETING')"
	}
}
