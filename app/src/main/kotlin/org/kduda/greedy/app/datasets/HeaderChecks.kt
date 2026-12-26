package org.kduda.greedy.app.datasets

import de.siegmar.fastcsv.reader.CsvParseException
import java.io.StringReader

/** The header row of an upload: finding it in the first bytes, and the rules for its names. */
object HeaderChecks {
	/** A condition and a decision. */
	const val MIN_COLUMNS = 2

	/** How many columns without a name are told by their positions. */
	private const val UNNAMED = 3

	/**
	 * Throws [UploadRejected] when a file with these [columns] is refused. Names compare as exact strings. One column may
	 * have an empty name.
	 */
	fun validate(columns: List<String>) {
		val unnamed = columns.indices.filter { columns[it].isEmpty() }
		val repeated =
			columns
				.groupingBy { it }
				.eachCount()
				.filterValues { it > 1 }
				.keys
		val problem =
			when {
				columns.size < MIN_COLUMNS -> TooFewColumns(columns.size)
				unnamed.size > 1 -> UnnamedColumns(unnamed.size, unnamed.take(UNNAMED).map { it + 1 })
				repeated.isNotEmpty() -> DuplicateColumns(repeated.toList())
				else -> return
			}
		throw UploadRejected(problem)
	}

	/**
	 * The header in [prefix], the first bytes of an upload, or null when it may go on after them. It is known once a
	 * second record starts; [complete] says that the upload ends here, so that none can follow.
	 *
	 * @throws UploadRejected [NotUtf8] when a name is in another encoding, [EmptyFile] or [HeaderOnly] when a complete
	 * upload has no row, [HeaderTooLong] when [limit] bytes do not hold the header, [MalformedCsv] when it is not CSV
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
		// What is not UTF-8 reads as U+FFFD, which makes different names look the same. That character may also be meant.
		if (header.any { REPLACEMENT in it }) checkEncoding(prefix, complete)
		if (startsAnother(records)) return header
		val problem =
			when {
				complete -> if (header.isEmpty()) EmptyFile else HeaderOnly
				prefix.size >= limit -> HeaderTooLong(limit)
				else -> return null
			}
		throw UploadRejected(problem)
	}

	/** Throws at the first byte that is not UTF-8. The last character may be cut off, unless the upload ends there. */
	private fun checkEncoding(
		prefix: ByteArray,
		complete: Boolean,
	) {
		val bytes = Utf8Lines(prefix.inputStream())
		if (complete) bytes.readAllBytes() else bytes.readNBytes(ByteArray(prefix.size), 0, prefix.size)
	}

	private const val REPLACEMENT = '\uFFFD'

	/** Whether another record follows, be it valid or not. */
	private fun startsAnother(records: Iterator<*>): Boolean =
		try {
			records.hasNext()
		} catch (_: CsvParseException) {
			true
		}
}
