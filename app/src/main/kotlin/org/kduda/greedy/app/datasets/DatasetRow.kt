package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import java.nio.charset.Charset
import java.sql.ResultSet
import java.util.UUID

/** A row of `datasets` as a [Dataset]. */
@CoveredByIntegrationTests
internal object DatasetRow {
	fun read(row: ResultSet) =
		Dataset(
			id = DatasetId(row.getLong("id")),
			key = row.getObject("key", UUID::class.java),
			owner = OwnerId(row.getLong("owner_id")),
			name = row.getString("name"),
			status = DatasetStatus.valueOf(row.getString("status")),
			sizeBytes = row.getLong("size_bytes"),
			columns = strings(row, "columns"),
			columnDigits = row.getArray("column_digits")?.let { digits(it) },
			charset = row.getString("charset")?.let(Charset::forName),
			rowCount = row.getLong("row_count").takeUnless { row.wasNull() },
			errorCode = row.getString("error_code"),
			errorArgs = strings(row, "error_args").orEmpty(),
			uploadedAt = row.getTimestamp("uploaded_at").toInstant(),
		)

	/** Text columns are kept as a negative number. */
	private fun digits(array: java.sql.Array): List<Int?> =
		(array.array as Array<*>).map { digits -> (digits as Int).takeIf { it >= 0 } }

	private fun strings(
		row: ResultSet,
		column: String,
	): List<String>? = row.getArray(column)?.let { array -> (array.array as Array<*>).map { it as String } }
}
