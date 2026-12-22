package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet

/**
 * The `datasets` table. What a user asks for takes their [OwnerId] and finds only their own; the methods without one
 * serve the background jobs. Every status change is conditional and says whether it happened.
 */
@Repository
@CoveredByIntegrationTests
class DatasetRepository(
	private val jdbc: JdbcTemplate,
) {
	fun insert(
		owner: OwnerId,
		name: String,
		sizeBytes: Long,
		status: DatasetStatus,
		uploadId: String?,
	): DatasetId =
		DatasetId(
			checkNotNull(
				jdbc.queryForObject(
					"insert into datasets (owner_id, name, size_bytes, status, upload_id) values (?, ?, ?, ?, ?) returning id",
					Long::class.java,
					owner.value,
					name,
					sizeBytes,
					status.name,
					uploadId,
				),
			),
		)

	fun find(
		owner: OwnerId,
		id: DatasetId,
	): Dataset? =
		jdbc
			.query("select * from datasets where id = ? and owner_id = ?", { row, _ -> dataset(row) }, id.value, owner.value)
			.singleOrNull()

	/** The large object with the dataset's original, or null when it is not stored or not [owner]'s. */
	fun original(
		owner: OwnerId,
		id: DatasetId,
	): Long? =
		jdbc
			.query(
				"select original_oid from datasets where id = ? and owner_id = ?",
				{ row, _ -> oid(row) },
				id.value,
				owner.value,
			).singleOrNull()

	/** The large object of a dataset in PREPARING, for the background job, or null in any other status. */
	fun originalToPrepare(id: DatasetId): Long? =
		jdbc
			.query(
				"select original_oid from datasets where id = ? and status = 'PREPARING'",
				{ row, _ -> oid(row) },
				id.value,
			).singleOrNull()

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
		rowCount: Long,
	): Boolean =
		jdbc.update(
			"update datasets set status = 'READY', columns = ?, row_count = ? where id = ? and status = 'PREPARING'",
			columns.toTypedArray(),
			rowCount,
			id.value,
		) == 1

	/** To FAILED from any status before READY. */
	fun failed(
		id: DatasetId,
		code: String,
		args: List<String>,
	): Boolean =
		jdbc.update(
			"update datasets set status = 'FAILED', error_code = ?, error_args = ? " +
				"where id = ? and status in ('UPLOADING', 'STORING', 'PREPARING')",
			code,
			args.toTypedArray(),
			id.value,
		) == 1

	private fun dataset(row: ResultSet) =
		Dataset(
			id = DatasetId(row.getLong("id")),
			owner = OwnerId(row.getLong("owner_id")),
			name = row.getString("name"),
			status = DatasetStatus.valueOf(row.getString("status")),
			sizeBytes = row.getLong("size_bytes"),
			columns = strings(row, "columns"),
			rowCount = row.getLong("row_count").takeUnless { row.wasNull() },
			errorCode = row.getString("error_code"),
			errorArgs = strings(row, "error_args").orEmpty(),
			uploadedAt = row.getTimestamp("uploaded_at").toInstant(),
		)

	private fun strings(
		row: ResultSet,
		column: String,
	): List<String>? = row.getArray(column)?.let { array -> (array.array as Array<*>).map { it as String } }

	private fun oid(row: ResultSet): Long? = row.getLong("original_oid").takeUnless { row.wasNull() }
}
