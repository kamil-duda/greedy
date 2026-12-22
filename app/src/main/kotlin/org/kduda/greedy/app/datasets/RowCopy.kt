package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.DatasetId
import org.postgresql.PGConnection
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component

/** The `dataset_rows` table: rows go in with one `COPY` per dataset. */
@Component
@CoveredByIntegrationTests
class RowCopy(
	private val jdbc: JdbcTemplate,
) {
	/** Copies [rows] in, in the transaction of the caller, and returns their number. A failing sequence cancels it. */
	fun copy(
		id: DatasetId,
		rows: Sequence<UploadRow>,
	): Long =
		checkNotNull(
			jdbc.execute(
				ConnectionCallback { connection ->
					val copy = connection.unwrap(PGConnection::class.java).copyAPI.copyIn(COPY)
					try {
						for (row in rows) {
							val line = CopyLines.line(id.value, row.number, row.values).toByteArray()
							copy.writeToCopy(line, 0, line.size)
						}
						copy.endCopy()
					} finally {
						if (copy.isActive) copy.cancelCopy()
					}
				},
			),
		)

	/** Refreshes the planner's statistics, which a query on one dataset among many depends on. */
	fun analyze() = jdbc.execute("analyze dataset_rows")

	private companion object {
		const val COPY = "copy dataset_rows (dataset_id, row_no, vals) from stdin (format csv)"
	}
}
