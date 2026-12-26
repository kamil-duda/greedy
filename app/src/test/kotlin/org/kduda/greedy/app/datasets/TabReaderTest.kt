package org.kduda.greedy.app.datasets

import com.sun.management.ThreadMXBean
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.InputStream
import java.io.SequenceInputStream
import java.lang.management.ManagementFactory
import java.nio.charset.Charset

class TabReaderTest {
	@Test
	fun `the example of the RSES guide is read`() {
		val table = read(THERAPY)

		table.columns shouldBe listOf("temperature", "headache", "cough", "catarrh", "disease")
		table.digits shouldBe listOf(1, 0, null, null, null)
		table.rows shouldBe
			listOf(
				UploadRow(1, 9, listOf("38.7", "7", "no", "no", "angina")),
				UploadRow(2, 10, listOf("38.3", "MISSING", "yes", "yes", "influenza")),
				UploadRow(3, 11, listOf("MISSING", "3", "no", "no", "cold")),
				UploadRow(4, 12, listOf("36.7", "1", "no", "no", "healthy")),
			)
	}

	@Test
	fun `names and values in either kind of quotes may have spaces and the other kind`() {
		val table =
			read(
				"TABLE 'my table'\nATTRIBUTES 2\n \"serum cholestoral\" numeric 0\n 'the \"end\"' symbolic\nOBJECTS 3\n" +
					"1 \"a b\"\n2 'say \"x\"'\n\"\" don't\n",
			)

		table.columns shouldBe listOf("serum cholestoral", "the \"end\"")
		table.rows.map { it.values } shouldBe listOf(listOf("1", "a b"), listOf("2", "say \"x\""), listOf("", "don't"))
	}

	@Test
	fun `keywords may be in small letters, and extra spaces, tabs, blank lines and any line end mean nothing`() {
		val table =
			read(
				"\uFEFF\n  table\t x \r\n\r\nAttributes   2\r a Numeric 2 \n\n\tb SYMBOLIC\nobjects 2\n\n" +
					"  1.50 \t y  \r\n \t \n2.25 n",
			)

		table.columns shouldBe listOf("a", "b")
		table.digits shouldBe listOf(2, null)
		table.rows.map { it.line to it.values } shouldBe listOf(10L to listOf("1.50", "y"), 12L to listOf("2.25", "n"))
	}

	@Test
	fun `a head that is not one of RSES is refused with its line`() {
		val refused =
			mapOf(
				"a,b\n1,2\n" to 1L,
				"\n\nATTRIBUTES 2\n" to 3L,
				"TABLES x\nATTRIBUTES 2\n" to 1L,
				"TABLE x\n a symbolic\n" to 2L,
				"TABLE x\nATTRIBUTES\n a symbolic\n" to 2L,
				"TABLE x\nATTRIBUTES two\n a symbolic\n" to 2L,
				"TABLE x\nATTRIBUTES -1\n a symbolic\n" to 2L,
				"TABLE x\nATTRIBUTES 2 3\n a symbolic\n" to 2L,
				"TABLE x\nATTRIBUTES 2\n a\n b symbolic\nOBJECTS 1\n1 2\n" to 3L,
				"TABLE x\nATTRIBUTES 2\n a symbolic\n b text\nOBJECTS 1\n1 2\n" to 4L,
				"TABLE x\nATTRIBUTES 2\n a numeric\n b symbolic\nOBJECTS 1\n1 2\n" to 3L,
				"TABLE x\nATTRIBUTES 2\n a numeric -1\n b symbolic\nOBJECTS 1\n1 2\n" to 3L,
				"TABLE x\nATTRIBUTES 2\n a symbolic 1\n b symbolic\nOBJECTS 1\n1 2\n" to 3L,
				"TABLE x\nATTRIBUTES 2\n serum level symbolic\n b symbolic\nOBJECTS 1\n1 2\n" to 3L,
				"TABLE x\nATTRIBUTES 2\n \"a symbolic\n b symbolic\nOBJECTS 1\n1 2\n" to 3L,
				"TABLE x\nATTRIBUTES 3\n a symbolic\n b symbolic\nOBJECTS 1\n1 2\n" to 5L,
				"TABLE x\nATTRIBUTES 1\n a symbolic\n b symbolic\nOBJECTS 1\n1 2\n" to 4L,
				"TABLE x\nATTRIBUTES 2\n a symbolic\n b symbolic\n1 2\n" to 5L,
				"TABLE x\nATTRIBUTES 2\n a symbolic\n b symbolic\nOBJECTS many\n1 2\n" to 5L,
				"TABLE x\nATTRIBUTES 2\n a symbolic\n b symbolic\n" to 5L,
				"TABLE x" to 2L,
			)

		for ((text, line) in refused) withClue(text) { problemOf(text) shouldBe NotRses(line) }
	}

	@Test
	fun `a quote that is not closed, or closed before the end of the value, is refused with its line`() {
		problemOf("$HEAD 3\n1 y\n2 \"n\n3 y\n") shouldBe NotRses(7)
		problemOf("$HEAD 1\n\"1\"0 y\n") shouldBe NotRses(6)
	}

	@Test
	fun `a row with too few or too many values is refused with its line`() {
		problemOf("$HEAD 2\n1 y\n2\n") shouldBe RaggedRow(7, 1, 2)
		problemOf("$HEAD 2\n1 y\n\n2 n o\n") shouldBe RaggedRow(8, 3, 2)
	}

	@Test
	fun `the rows have to be as many as the file says`() {
		problemOf("$HEAD 3\n1 y\n2 n\n") shouldBe WrongRowCount(announced = 3, found = 2)
		problemOf("$HEAD 1\n1 y\n2 n\n3 y\n") shouldBe WrongRowCount(announced = 1, found = 3)
		problemOf("$HEAD 1\n") shouldBe WrongRowCount(announced = 1, found = 0)
		problemOf("$HEAD 0\n") shouldBe HeaderOnly
		problemOf(" \n\n") shouldBe EmptyFile

		val problem = WrongRowCount(announced = 3, found = 2)
		problem.code shouldBe "wrong-row-count"
		problem.args shouldBe listOf("3", "2")
		problem.message() shouldBe "The file announces 3 rows, but has 2."
		NotRses(4).code shouldBe "not-rses"
		NotRses(4).args shouldBe listOf("4")
		NotRses(4).message() shouldBe "Line 4 is not what a data file of RSES has there."
	}

	@Test
	fun `names are held to the same rules as in a CSV file`() {
		problemOf("TABLE x\nATTRIBUTES 1\n a symbolic\nOBJECTS 1\n1\n") shouldBe TooFewColumns(1)
		problemOf("TABLE x\nATTRIBUTES 3\n a symbolic\n b symbolic\n a symbolic\nOBJECTS 1\n1 2 3\n") shouldBe
			DuplicateColumns(listOf("a"))
		problemOf("TABLE x\nATTRIBUTES 2\n \"\" symbolic\n '' symbolic\nOBJECTS 1\n1 2\n") shouldBe
			UnnamedColumns(2, listOf(1, 2))
	}

	@Test
	fun `Polish letters are read from UTF-8 and from ISO-8859-2`() {
		val text = "TABLE x\nATTRIBUTES 2\n gorączka symbolic\n b symbolic\nOBJECTS 1\nżółć ś\n"

		for (charset in listOf(Charsets.UTF_8, LATIN_2)) {
			val table = read(text.toByteArray(charset))
			table.columns shouldBe listOf("gorączka", "b")
			table.rows.single().values shouldBe listOf("żółć", "ś")
		}
	}

	@Test
	fun `one letter far down decides the letters of the whole file`() {
		val rows = "żółć y\n".toByteArray(LATIN_2)
		val file = "$HEAD 5001\n".toByteArray() + "1 y\n".repeat(5000).toByteArray() + rows

		read(file).rows.last().values shouldBe listOf("żółć", "y")
	}

	@Test
	fun `what is no letter in either is refused with its line`() {
		val windows1250 = "$HEAD 1\nś y\n".toByteArray(Charset.forName("windows-1250"))

		problemOf(windows1250) shouldBe NotUtf8(6)
		problemOf("$HEAD 2\n1 y\n\u0000 n\n".toByteArray()) shouldBe NulCharacter(7)
		problemOf("$HEAD 2\n1 ż\n\u0000 n\n".toByteArray(LATIN_2)) shouldBe NulCharacter(7)
	}

	@Test
	fun `the head is known once the line with the number of rows has arrived whole`() {
		val whole = "$HEAD 25\n"

		for (length in 0 until whole.length) {
			withClue(whole.take(length)) { head(whole.take(length), complete = false) shouldBe null }
		}
		head(whole, complete = false) shouldBe listOf("a", "d")
		head("${whole}1 \"", complete = false) shouldBe listOf("a", "d")
		head(whole.trimEnd(), complete = true) shouldBe listOf("a", "d")
	}

	@Test
	fun `a head that breaks off is refused once nothing can follow, and at once when a line is wrong`() {
		shouldThrow<UploadRejected> { head("TABLE x\nATTRI", complete = true) }.problem shouldBe NotRses(2)
		shouldThrow<UploadRejected> { head("TABLE x\nATTRIBUTES 2\n", complete = true) }.problem shouldBe NotRses(3)
		shouldThrow<UploadRejected> { head("a,b\n1", complete = false) }.problem shouldBe NotRses(1)
		shouldThrow<UploadRejected> { head("\n", complete = true) }.problem shouldBe EmptyFile
		shouldThrow<UploadRejected> { head(HEAD.take(20), complete = false, limit = 20) }.problem shouldBe HeaderTooLong(20)
		problemOf("$HEAD 1\n1 y\n", limit = 20) shouldBe HeaderTooLong(20)
	}

	@Test
	fun `a line without end is refused before it fills the memory`() {
		val head = "$HEAD 1\n".toByteArray()

		shouldThrow<UploadRejected> {
			TabReader
				.open(
					SequenceInputStream(head.inputStream(), Endless('x')),
					LIMIT,
					Charsets.UTF_8,
				).use { it.rows().count() }
		}.problem shouldBe NotRses(6)
	}

	@Test
	fun `a row of nothing but short values does not fill the memory either`() {
		val values = 6_000_000
		val file = ("$HEAD 1\n" + "1 ".repeat(values) + "\n").toByteArray()
		val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
		val before = threads.currentThreadAllocatedBytes

		problemOf(file) shouldBe RaggedRow(6, values, 2)

		// the line takes 12 MB as text, and its values would take 300 MB
		threads.currentThreadAllocatedBytes - before shouldBeLessThan 100L * LIMIT
	}

	private class Table(
		val columns: List<String>,
		val digits: List<Int?>?,
		val rows: List<UploadRow>,
	)

	/** The same letter for ever. */
	private class Endless(
		private val letter: Char,
	) : InputStream() {
		override fun read() = letter.code

		override fun read(
			buffer: ByteArray,
			offset: Int,
			length: Int,
		): Int {
			buffer.fill(letter.code.toByte(), offset, offset + length)
			return length
		}
	}

	private fun read(text: String) = read(text.toByteArray())

	private fun read(
		bytes: ByteArray,
		limit: Int = LIMIT,
	): Table =
		TabReader.open(bytes.inputStream(), limit, TabReader.charset(bytes.inputStream())).use {
			Table(it.columns, it.declaredDigits, it.rows().toList())
		}

	private fun head(
		text: String,
		complete: Boolean,
		limit: Int = LIMIT,
	) = TabReader.columns(text.toByteArray(), complete, limit)

	private fun problemOf(
		text: String,
		limit: Int = LIMIT,
	) = problemOf(text.toByteArray(), limit)

	private fun problemOf(
		bytes: ByteArray,
		limit: Int = LIMIT,
	) = shouldThrow<UploadRejected> { read(bytes, limit) }.problem

	private companion object {
		const val LIMIT = 1024 * 1024
		val LATIN_2: Charset = Charset.forName("ISO-8859-2")

		/** Five lines, but for the number of rows at the end of the last. */
		const val HEAD = "TABLE x\nATTRIBUTES 2\n a numeric 0\n d symbolic\nOBJECTS"

		/** Figure A.1 of the RSES 2.2 User's Guide. */
		val THERAPY =
			"""
			TABLE therapy
			ATTRIBUTES 5
			 temperature numeric 1
			 headache numeric 0
			 cough symbolic
			 catarrh symbolic
			 disease symbolic
			OBJECTS 4
			 38.7    7       no  no  angina
			 38.3    MISSING yes yes influenza
			 MISSING 3       no  no  cold
			 36.7    1       no  no  healthy
			""".trimIndent()
	}
}
