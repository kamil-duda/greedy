package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.util.UUID

/** What a dataset is known by: its id inside, its random key in addresses. */
data class NewDataset(
	val id: DatasetId,
	val key: UUID,
)

/** What a user keeps: refused files count until they are deleted, those being deleted do not. */
data class Usage(
	val files: Int,
	val bytes: Long,
)

/**
 * A user's datasets: every method takes their [OwnerId] and finds only their own. [DatasetProgress] is for the
 * background jobs.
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
	): NewDataset =
		jdbc
			.query(
				"insert into datasets (owner_id, name, size_bytes, status, upload_id) values (?, ?, ?, ?, ?) returning id, key",
				{ row, _ -> NewDataset(DatasetId(row.getLong("id")), row.getObject("key", UUID::class.java)) },
				owner.value,
				name,
				sizeBytes,
				status.name,
				uploadId,
			).single()

	/** An upload under way counts with the length it announced. */
	fun usage(owner: OwnerId): Usage =
		jdbc
			.query(
				"select count(*), coalesce(sum(size_bytes), 0) from datasets where owner_id = ? and status <> 'DELETING'",
				{ row, _ -> Usage(row.getInt(1), row.getLong(2)) },
				owner.value,
			).single()

	fun find(
		owner: OwnerId,
		id: DatasetId,
	): Dataset? =
		jdbc
			.query("select * from datasets where id = ? and owner_id = ?", { row, _ -> dataset(row) }, id.value, owner.value)
			.singleOrNull()

	/** [owner]'s dataset whose tus upload [uploadId] still runs. */
	fun uploading(
		owner: OwnerId,
		uploadId: String,
	): DatasetId? =
		jdbc
			.query(
				"select id from datasets where owner_id = ? and upload_id = ? and status = 'UPLOADING'",
				{ row, _ -> DatasetId(row.getLong("id")) },
				owner.value,
				uploadId,
			).singleOrNull()

	/** Sets DELETING and returns the status before it, or null when the dataset does not exist or is not [owner]'s. */
	fun markDeleting(
		owner: OwnerId,
		id: DatasetId,
	): DatasetStatus? =
		jdbc
			.query(
				"update datasets set status = 'DELETING' where id = ? and owner_id = ? returning old.status",
				{ row, _ -> DatasetStatus.valueOf(row.getString(1)) },
				id.value,
				owner.value,
			).singleOrNull()

	/** The large object with the dataset's original, or null when it is not stored, being deleted or not [owner]'s. */
	fun original(
		owner: OwnerId,
		id: DatasetId,
	): Long? =
		jdbc
			.query(
				"select original_oid from datasets where id = ? and owner_id = ? and status <> 'DELETING'",
				{ row, _ -> oid(row) },
				id.value,
				owner.value,
			).singleOrNull()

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
