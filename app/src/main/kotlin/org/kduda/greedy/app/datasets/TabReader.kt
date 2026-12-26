package org.kduda.greedy.app.datasets

import java.io.InputStream
import java.io.OutputStream
import java.io.Reader
import java.io.SequenceInputStream
import java.nio.charset.Charset

/**
 * Reads a data file of RSES 2.2 (`.tab`; User's Guide, A.1): its name, its columns with their kinds, the number of its
 * rows, then the rows. Words are separated by white space; one with spaces is in quotes of either kind.
 */
object TabReader {
	private const val LF = '\n'.code.toByte()
	private const val CR = '\r'.code.toByte()

	/** What RSES reads, and has the letters of Polish. */
	private val LATIN_2 = Charset.forName("ISO-8859-2")

	/**
	 * How the letters of a file are written, by all its bytes: UTF-8 when they are nothing else, or else ISO-8859-2.
	 *
	 * @throws UploadRejected [NulCharacter]
	 */
	fun charset(file: InputStream): Charset =
		try {
			Utf8Lines(file).transferTo(OutputStream.nullOutputStream())
			Charsets.UTF_8
		} catch (e: UploadRejected) {
			if (e.problem !is NotUtf8) throw e
			LATIN_2
		}

	/**
	 * The names of the columns in [prefix], the first bytes of an upload, or null when they may go on after it.
	 * [complete] says that the upload ends here.
	 *
	 * @throws UploadRejected [NotRses] at the first line that is wrong, [EmptyFile] when a complete upload has nothing,
	 * [HeaderTooLong] when [limit] bytes do not hold everything before the rows
	 */
	fun columns(
		prefix: ByteArray,
		complete: Boolean,
		limit: Int,
	): List<String>? {
		// a line that is cut off says nothing yet
		val end = if (complete) prefix.size else prefix.indexOfLast { it == LF || it == CR } + 1
		val bytes = withoutByteOrderMark(prefix.copyOf(end))
		val lines = TabLines(bytes.inputStream(), charset(bytes.inputStream()))
		return try {
			TabHead.read(lines).names
		} catch (e: UploadRejected) {
			when {
				complete || !lines.isOver -> throw e
				prefix.size >= limit -> throw UploadRejected(HeaderTooLong(limit))
				else -> null
			}
		}
	}

	/**
	 * Opens [input], which is written in [charset], and reads everything before its rows, which must fit in [headerLimit]
	 * bytes.
	 *
	 * @throws UploadRejected when that is refused
	 */
	fun open(
		input: InputStream,
		headerLimit: Int,
		charset: Charset,
	): UploadTable {
		val prefix = input.readNBytes(headerLimit)
		columns(prefix, complete = prefix.size < headerLimit, headerLimit)
		val lines = TabLines(SequenceInputStream(withoutByteOrderMark(prefix).inputStream(), input), charset)
		return TabTable(TabHead.read(lines), lines).also { HeaderChecks.validate(it.columns) }
	}
}

private class TabTable(
	private val head: TabHead,
	private val lines: TabLines,
) : UploadTable {
	override val columns = head.names

	override val declaredDigits = head.digits

	override fun rows(): Sequence<UploadRow> =
		sequence {
			var count = 0L
			while (true) {
				val line = lines.next(columns.size) ?: break
				if (line.count != columns.size) throw UploadRejected(RaggedRow(line.number, line.count, columns.size))
				yield(UploadRow(++count, line.number, line.words))
			}
			if (count != head.rows) throw UploadRejected(WrongRowCount(head.rows, count))
			if (count == 0L) throw UploadRejected(HeaderOnly)
		}

	override fun close() = lines.close()
}

/** What stands before the rows. */
private class TabHead(
	val names: List<String>,
	val digits: List<Int?>,
	val rows: Long,
) {
	companion object {
		/** Enough to see that a line has more words than it may have. */
		private const val MOST_WORDS = 4

		fun read(lines: TabLines): TabHead {
			val table = lines.next(MOST_WORDS) ?: throw UploadRejected(EmptyFile)
			table.check { word(0, "TABLE") }
			val count = lines.number("ATTRIBUTES")
			val names = mutableListOf<String>()
			val digits = mutableListOf<Int?>()
			while (names.size < count) {
				val attribute = lines.expected()
				names += attribute.words.first()
				digits += attribute.digits()
			}
			return TabHead(names, digits, lines.number("OBJECTS"))
		}

		/** The next line has to be [keyword] and a number. */
		private fun TabLines.number(keyword: String): Long {
			val line = expected()
			val number = line.words.getOrNull(1)?.toLongOrNull() ?: -1
			line.check { count == 2 && word(0, keyword) && number >= 0 }
			return number
		}

		/** The kind of a column, after its name: `symbolic`, or `numeric` with a number of digits. */
		private fun TabLine.digits(): Int? {
			val kind = words.drop(1)
			val digits = kind.getOrNull(1)?.toIntOrNull()?.takeIf { it >= 0 }
			check { if (word(1, "numeric")) kind.size == 2 && digits != null else kind.size == 1 && word(1, "symbolic") }
			return digits
		}

		private fun TabLines.expected(): TabLine = next(MOST_WORDS) ?: throw UploadRejected(NotRses(lineNumber + 1))

		private fun TabLine.word(
			place: Int,
			keyword: String,
		) = words.getOrNull(place).equals(keyword, ignoreCase = true)

		private inline fun TabLine.check(isRight: TabLine.() -> Boolean) {
			if (!isRight()) throw UploadRejected(NotRses(number))
		}
	}
}

/** Line [number] of a file, from 1: how many words it has, and the first of them. */
private class TabLine(
	val number: Long,
	val words: List<String>,
	val count: Int,
)

/** The lines of a file that are not blank, in words. `\n`, `\r\n` and a lone `\r` each end a line. */
private class TabLines(
	input: InputStream,
	private val charset: Charset,
) : AutoCloseable {
	private val reader: Reader = input.bufferedReader(charset)
	private val text = StringBuilder()
	private var afterCarriageReturn = false

	/** The line read last, from 1. */
	var lineNumber = 0L
		private set

	/** Whether a line was asked for after the last. */
	var isOver = false
		private set

	/**
	 * The next line that is not blank with its first [most] words, or null after the last.
	 *
	 * @throws UploadRejected [NotRses] for quotes that are not in pairs around a word, or a line without end
	 */
	fun next(most: Int): TabLine? {
		while (readLine()) {
			val line = words(most)
			if (line.count > 0) return line
		}
		isOver = true
		return null
	}

	override fun close() = reader.close()

	private fun readLine(): Boolean {
		text.setLength(0)
		var letter = reader.read()
		if (afterCarriageReturn && letter == '\n'.code) letter = reader.read()
		afterCarriageReturn = false
		if (letter < 0) return false
		lineNumber++
		while (letter >= 0 && letter != '\n'.code && letter != '\r'.code) {
			add(letter.toChar())
			letter = reader.read()
		}
		afterCarriageReturn = letter == '\r'.code
		return true
	}

	private fun add(letter: Char) {
		val problem =
			when {
				letter == '\u0000' -> NulCharacter(lineNumber)

				// in one byte per letter these stand for no letter: the file is in yet another encoding
				letter in '\u0080'..'\u009F' && charset != Charsets.UTF_8 -> NotUtf8(lineNumber)

				text.length == LONGEST -> NotRses(lineNumber)

				else -> null
			}
		if (problem != null) throw UploadRejected(problem)
		text.append(letter)
	}

	private fun words(most: Int): TabLine {
		val words = ArrayList<String>(minOf(most, text.length))
		var count = 0
		var start = wordFrom(0)
		while (start < text.length) {
			val isQuoted = text[start] == '"' || text[start] == '\''
			val first = if (isQuoted) start + 1 else start
			val end = if (isQuoted) text.indexOf("${text[start]}", first) else endOfWord(start)
			val next = if (isQuoted) end + 1 else end
			if (end < 0 || (next < text.length && !isSpace(next))) throw wrong()
			if (count++ < most) words += text.substring(first, end)
			start = wordFrom(next)
		}
		return TabLine(lineNumber, words, count)
	}

	private fun wordFrom(place: Int): Int {
		var start = place
		while (start < text.length && isSpace(start)) start++
		return start
	}

	private fun endOfWord(start: Int): Int {
		var end = start
		while (end < text.length && !isSpace(end)) end++
		return end
	}

	private fun isSpace(place: Int) = text[place] <= ' '

	private fun wrong() = UploadRejected(NotRses(lineNumber))

	private companion object {
		/** As much as one value of a CSV file may take. */
		const val LONGEST = 16 * 1024 * 1024
	}
}
