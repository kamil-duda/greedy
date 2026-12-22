package org.kduda.greedy.app.datasets

/** Lines for `COPY dataset_rows (dataset_id, row_no, vals) FROM STDIN (FORMAT csv)`. */
object CopyLines {
	/**
	 * One row: its values as a PostgreSQL array literal with every element quoted, which keeps an empty value and the
	 * text `NULL` apart from null, the literal then quoted as a CSV field.
	 */
	fun line(
		datasetId: Long,
		rowNo: Long,
		values: List<String>,
	): String {
		val literal =
			values.joinToString(",", "{", "}") { "\"${it.replace("\\", "\\\\").replace("\"", "\\\"")}\"" }
		return "$datasetId,$rowNo,\"${literal.replace("\"", "\"\"")}\"\n"
	}
}
