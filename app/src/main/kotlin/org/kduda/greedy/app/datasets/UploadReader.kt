package org.kduda.greedy.app.datasets

import de.siegmar.fastcsv.reader.CsvParseException
import de.siegmar.fastcsv.reader.CsvReader
import de.siegmar.fastcsv.reader.CsvRecord
import de.siegmar.fastcsv.reader.CsvRecordHandler
import de.siegmar.fastcsv.reader.FieldMismatchStrategy
import java.io.InputStream
import java.io.Reader
import java.io.SequenceInputStream
import java.io.UncheckedIOException

/** A data row: its [number] from 1, the [line] of the file it starts on (the header is on line 1) and its values. */
data class UploadRow(
	val number: Long,
	val line: Long,
	val values: List<String>,
)

/** An uploaded file being read: its header, then its rows, once and lazily. Closing it closes the input. */
interface UploadTable : AutoCloseable {
	/** The header's names. */
	val columns: List<String>

	/**
	 * Per column the digits after the point of its numbers, or null for text, as the file says itself; null when it does
	 * not say.
	 */
	val declaredDigits: List<Int?>?

	/** The rows after the header, blank lines skipped. Throws [UploadRejected] at the first bad one. */
	fun rows(): Sequence<UploadRow>
}

private class CsvTable(
	private val reader: CsvReader<CsvRecord>,
) : UploadTable {
	private val records = reader.iterator()
	private var line = 0L

	override val columns: List<String> = checkNotNull(nextRecord()) { "the header was checked before" }.fields

	override val declaredDigits = null

	override fun rows(): Sequence<UploadRow> =
		generateSequence(::nextRecord).mapIndexed { index, record ->
			if (record.fieldCount != columns.size) {
				throw UploadRejected(RaggedRow(record.startingLineNumber, record.fieldCount, columns.size))
			}
			UploadRow(index + 1L, record.startingLineNumber, record.fields)
		}

	override fun close() = reader.close()

	@Suppress("SwallowedException") // the wrapper adds nothing to the IOException inside it
	private fun nextRecord(): CsvRecord? =
		try {
			if (records.hasNext()) records.next().also { line = it.startingLineNumber } else null
		} catch (e: CsvParseException) {
			// FastCSV wraps what the input throws, UploadRejected included
			throw e.cause ?: malformed(e, line)
		} catch (e: UncheckedIOException) {
			throw checkNotNull(e.cause)
		}
}

/** Reads an uploaded file as RFC 4180 CSV in strict UTF-8, every value a string kept as it is. */
object UploadReader {
	/**
	 * Opens [input] and reads its header, which must fit in [headerLimit] bytes.
	 *
	 * @throws UploadRejected when the header, or a byte read ahead with it, is refused
	 */
	fun open(
		input: InputStream,
		headerLimit: Int,
	): UploadTable {
		val prefix = input.readNBytes(headerLimit)
		HeaderChecks.firstRecord(prefix, complete = prefix.size < headerLimit, headerLimit)
		val whole = SequenceInputStream(withoutByteOrderMark(prefix).inputStream(), input)
		return CsvTable(csvRecords(Utf8Lines(whole).reader(), allowUnclosedQuote = false, headerLimit))
			.also { HeaderChecks.validate(it.columns) }
	}
}

/**
 * The records of RFC 4180 CSV, blank lines skipped. A record may have as many values as a header of [headerLimit] bytes
 * can name. One with more is a syntax error, so that a row of nothing but commas does not fill the memory.
 */
internal fun csvRecords(
	csv: Reader,
	allowUnclosedQuote: Boolean,
	headerLimit: Int,
): CsvReader<CsvRecord> =
	CsvReader
		.builder()
		.skipEmptyLines(true)
		.extraFieldStrategy(FieldMismatchStrategy.IGNORE)
		.missingFieldStrategy(FieldMismatchStrategy.IGNORE)
		.allowUnclosedQuote(allowUnclosedQuote)
		.build(CsvRecordHandler.builder().maxFields(headerLimit + 1).build(), csv)

private val BYTE_ORDER_MARK = "\uFEFF".toByteArray()

/** The first bytes of an upload without the byte order mark that spreadsheets put in front of UTF-8. */
internal fun withoutByteOrderMark(prefix: ByteArray): ByteArray {
	val marked = prefix.take(BYTE_ORDER_MARK.size) == BYTE_ORDER_MARK.asList()
	return if (marked) prefix.copyOfRange(BYTE_ORDER_MARK.size, prefix.size) else prefix
}

private val STARTING_LINE = Regex("""record starting at line (\d+)""", RegexOption.IGNORE_CASE)

/** The problem behind a syntax error of FastCSV, which gives the record's line in some of its messages only. */
internal fun malformed(
	error: CsvParseException,
	previousLine: Long,
): UploadRejected {
	val match = STARTING_LINE.find("$error")
	val line = if (match == null) previousLine + 1 else match.groupValues[1].toLong()
	return UploadRejected(MalformedCsv(line))
}
