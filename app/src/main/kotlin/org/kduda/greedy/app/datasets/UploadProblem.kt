package org.kduda.greedy.app.datasets

/**
 * Why an uploaded file is refused: a stable [code] with its [args], and the reason in plain English for logs and tests.
 * A row is named by the line of the file it starts on, the header being on line 1.
 */
sealed interface UploadProblem {
	val code: String
	val args: List<String>

	fun message(): String
}

data class NotUtf8(
	val line: Long,
) : UploadProblem {
	override val code = "not-utf8"
	override val args = listOf("$line")

	override fun message() = "Row $line contains bytes that are not UTF-8 text."
}

data class NulCharacter(
	val line: Long,
) : UploadProblem {
	override val code = "nul-character"
	override val args = listOf("$line")

	override fun message() = "Row $line contains a NUL character."
}

data class MalformedCsv(
	val line: Long,
) : UploadProblem {
	override val code = "malformed-csv"
	override val args = listOf("$line")

	override fun message() =
		"Row $line is not valid CSV: a quoted value is not closed, or has text after its closing quote."
}

data class RaggedRow(
	val line: Long,
	val values: Int,
	val columns: Int,
) : UploadProblem {
	override val code = "ragged-row"
	override val args = listOf("$line", "$values", "$columns")

	override fun message() = "Row $line has ${counted(values, "value")}, but the header has ${counted(columns, "column")}."

	private fun counted(
		count: Int,
		noun: String,
	) = if (count == 1) "1 $noun" else "$count ${noun}s"
}

data class HeaderTooLong(
	val limitBytes: Int,
) : UploadProblem {
	override val code = "header-too-long"
	override val args = listOf("$limitBytes")

	override fun message() = "The header row is longer than $limitBytes bytes."
}

data object EmptyFile : UploadProblem {
	override val code = "empty-file"
	override val args = emptyList<String>()

	override fun message() = "The file is empty."
}

data object HeaderOnly : UploadProblem {
	override val code = "header-only"
	override val args = emptyList<String>()

	override fun message() = "The file has a header row but no data rows."
}

data class TooFewColumns(
	val count: Int,
) : UploadProblem {
	override val code = "too-few-columns"
	override val args = listOf("$count")

	override fun message() = "The file needs at least ${HeaderChecks.MIN_COLUMNS} columns, but its header has $count."
}

data class DuplicateColumns(
	val names: List<String>,
) : UploadProblem {
	override val code = "duplicate-column-names"
	override val args = names

	override fun message(): String {
		val quoted = names.joinToString { "`$it`" }
		return "Column names must be unique; $quoted ${if (names.size == 1) "appears" else "appear"} more than once."
	}
}

/** [count] columns have an empty name, the [first] of them at these positions, counted from 1. */
data class UnnamedColumns(
	val count: Int,
	val first: List<Int>,
) : UploadProblem {
	override val code = "unnamed-columns"
	override val args = listOf("$count") + first.map(Int::toString)

	override fun message() = "$count columns have no name, the first at ${first.joinToString()}."
}

/**
 * Line [line] of a `.tab` file is not one of a data file of RSES: a word is missing or wrong, or a quote is not closed.
 */
data class NotRses(
	val line: Long,
) : UploadProblem {
	override val code = "not-rses"
	override val args = listOf("$line")

	override fun message() = "Line $line is not what a data file of RSES has there."
}

/** A `.tab` file says how many rows it has, and has another number of them. */
data class WrongRowCount(
	val announced: Long,
	val found: Long,
) : UploadProblem {
	override val code = "wrong-row-count"
	override val args = listOf("$announced", "$found")

	override fun message() = "The file announces $announced rows, but has $found."
}

/** Refuses an uploaded file because of [problem]. */
class UploadRejected(
	val problem: UploadProblem,
) : RuntimeException(problem.message())
