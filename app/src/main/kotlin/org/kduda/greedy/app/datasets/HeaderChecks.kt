package org.kduda.greedy.app.datasets

import de.siegmar.fastcsv.reader.CsvParseException
import java.io.StringReader

/** The header row of an upload: finding it in the first bytes, and the rules for its names. */
object HeaderChecks {
	/** A condition and a decision. */
	const val MIN_COLUMNS = 2

	/** Throws [UploadRejected] when a file with these [columns] is refused. Names compare as exact strings. */
	fun validate(columns: List<String>) {
		if (columns.size < MIN_COLUMNS) throw UploadRejected(TooFewColumns(columns.size))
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
	 * second record starts; [complete] says that the upload ends here, so that none can follow.
	 *
	 * @throws UploadRejected [EmptyFile] or [HeaderOnly] when a complete upload has no row, [HeaderTooLong] when
	 * [limit] bytes do not hold the header, [MalformedCsv] when it is not CSV
	 */
	fun firstRecord(
		prefix: ByteArray,
		complete: Boolean,
		limit: Int,
	): List<String>? {
		// an unclosed quote is where the prefix ends, unless the upload ends there too
		val text = withoutByteOrderMark(prefix).decodeToString()
		val records = csvRecords(StringReader(text), allowUnclosedQuote = !complete, limit).iterator()
		val header =
			try {
				if (records.hasNext()) records.next().fields else emptyList()
			} catch (e: CsvParseException) {
				throw malformed(e, previousLine = 0)
			}
		if (startsAnother(records)) return header
		val problem =
			when {
				complete -> if (header.isEmpty()) EmptyFile else HeaderOnly
				prefix.size >= limit -> HeaderTooLong(limit)
				else -> return null
			}
		throw UploadRejected(problem)
	}

	/** Whether another record follows, be it valid or not. */
	private fun startsAnother(records: Iterator<*>): Boolean =
		try {
			records.hasNext()
		} catch (_: CsvParseException) {
			true
		}
}
