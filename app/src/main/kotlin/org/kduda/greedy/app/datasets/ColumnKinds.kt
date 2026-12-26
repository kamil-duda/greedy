package org.kduda.greedy.app.datasets

import org.kduda.greedy.rules.MissingValues
import java.nio.charset.Charset

/**
 * What the values of a file's columns are, as an RSES file has to say it: numbers or texts, and in which character set.
 * Fed with every row while a file is read in, because the app cannot read the rows afterwards. Missing values
 * ([MissingValues]) say nothing about a column.
 *
 * @param names of the columns, whose letters count too
 * @param declared what the file says of its columns itself, which is then not looked for: as [digits]
 */
class ColumnKinds(
	names: List<String>,
	private val declared: List<Int?>? = null,
) {
	private val columns = List(names.size) { Column() }
	private val candidates = CHARSETS.toMutableList()

	init {
		names.forEach(::readLetters)
	}

	fun add(values: List<String>) {
		for (index in columns.indices) {
			val value = values[index]
			// a number has no letters to look at
			if (declared != null || !columns[index].isNumber(value)) readLetters(value)
		}
	}

	/** Per column how many digits after the point its numbers have, or null for text. */
	val digits: List<Int?> get() = declared ?: columns.map { it.digits }

	/** The first character set RSES reads that has every letter of the file, or UTF-8 when none has. */
	val charset: Charset get() = candidates.firstOrNull()?.charset ?: Charsets.UTF_8

	private fun readLetters(text: String) {
		if (candidates.isEmpty()) return
		for (letter in text) {
			if (letter.code > ASCII) candidates.removeAll { letter !in it.letters }
		}
	}

	/** A column of numbers, as long as no two spellings can mean the same number. */
	private class Column {
		private var text = false
		private var fewest = Int.MAX_VALUE
		private var most = -1
		private var endsInZero = false

		val digits: Int? get() = most.takeIf { !text && it >= 0 && (fewest == most || !endsInZero) }

		/** Takes the next value in, and says whether it is a number. After the first text none counts as one. */
		fun isNumber(value: String): Boolean {
			val digits = if (text) NO_NUMBER else digitsAfterPoint(value)
			if (digits == NO_NUMBER) {
				text = text || !MissingValues.isMissing(value)
			} else {
				fewest = minOf(fewest, digits)
				most = maxOf(most, digits)
				if (digits > 0 && value.last() == '0') endsInZero = true
			}
			return digits != NO_NUMBER
		}
	}

	private class Candidate(
		val charset: Charset,
	) {
		/** What its bytes above ASCII stand for. */
		val letters: Set<Char> = String(ByteArray(BYTES - ASCII - 1) { (it + ASCII + 1).toByte() }, charset).toSet()
	}

	companion object {
		private const val NO_NUMBER = -1

		/** So many digits every number of a computer keeps, whatever it is. */
		private const val EXACT_DIGITS = 15
		private const val ASCII = 0x7F
		private const val BYTES = 0x100
		private val CHARSETS = listOf("ISO-8859-2", "ISO-8859-1").map { Candidate(Charset.forName(it)) }

		/**
		 * The digits after the point of `-?(0|[1-9][0-9]*)([.][0-9]+)?`, or [NO_NUMBER] for any other text, a zero with a
		 * minus and a number too long to be exact. Letter by letter, since every value of a file goes through it.
		 */
		private fun digitsAfterPoint(value: String): Int {
			val start = if (value.startsWith('-')) 1 else 0
			val point = endOfDigits(value, start)
			val end = if (value.startsWith(".", point)) endOfDigits(value, point + 1) else point
			val whole = point - start
			val fraction = maxOf(end - point - 1, 0)
			val isPlain = whole == 1 || (whole > 1 && value[start] != '0')
			return when {
				!isPlain || end != value.length || value.endsWith('.') -> NO_NUMBER
				whole + fraction > EXACT_DIGITS -> NO_NUMBER
				start == 1 && value.none { it in '1'..'9' } -> NO_NUMBER
				else -> fraction
			}
		}

		private fun endOfDigits(
			value: String,
			from: Int,
		): Int {
			var end = from
			while (end < value.length && value[end] in '0'..'9') end++
			return end
		}
	}
}
