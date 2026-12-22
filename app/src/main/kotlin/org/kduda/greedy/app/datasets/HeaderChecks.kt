package org.kduda.greedy.app.datasets

import de.siegmar.fastcsv.reader.CsvParseException

/** The header row of an upload: finding it in the first bytes, and the rules for its names. */
object HeaderChecks {
	/** Throws [UploadRejected] when a file with these [columns] is refused. Names compare as exact strings. */
	fun validate(columns: List<String>) {
		val repeated =
			columns
				.groupingBy { it }
				.eachCount()
				.filterValues { it > 1 }
				.keys
		if (repeated.isNotEmpty()) throw UploadRejected(DuplicateColumns(repeated.toList()))
	}

	/**
	 * The header in [prefix], the first bytes of an upload, or null when it may go on after them. It is known once a
	 * second record starts, or when [complete] says that the upload ends here; an empty upload has no columns.
	 *
	 * @throws UploadRejected [HeaderTooLong] when [limit] bytes do not hold the header, [MalformedCsv] when it is not CSV
	 */
	fun firstRecord(
		prefix: ByteArray,
		complete: Boolean,
		limit: Int,
	): List<String>? {
		// an unclosed quote is where the prefix ends, unless the upload ends there too
		val records =
			csvReader()
				.allowUnclosedQuote(
					!complete,
				).ofCsvRecord(withoutByteOrderMark(prefix).decodeToString())
				.iterator()
		val header =
			try {
				if (records.hasNext()) records.next().fields else emptyList()
			} catch (e: CsvParseException) {
				throw malformed(e, previousLine = 0)
			}
		return when {
			complete || startsAnother(records) -> header
			prefix.size >= limit -> throw UploadRejected(HeaderTooLong(limit))
			else -> null
		}
	}

	/** Whether another record follows, be it valid or not. */
	private fun startsAnother(records: Iterator<*>): Boolean =
		try {
			records.hasNext()
		} catch (_: CsvParseException) {
			true
		}
}
