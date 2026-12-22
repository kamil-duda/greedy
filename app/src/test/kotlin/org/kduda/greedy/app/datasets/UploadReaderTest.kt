package org.kduda.greedy.app.datasets

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.concurrent.TimeUnit

class UploadReaderTest {
	@Test
	fun `quoted values are read as RFC 4180 says, a doubled quote as one quote (registry 14)`() {
		read("a,b,d\n\"x,1\",p,y\n\"say \"\"hi\"\"\",q,n\n").second.map { it.values } shouldBe
			listOf(listOf("x,1", "p", "y"), listOf("say \"hi\"", "q", "n"))
	}

	@Test
	fun `a quoted line break, leading and trailing spaces and an empty value are kept`() {
		read("a,b,c\n\"two\nlines\", padded ,x\nl,,r\n").second.map { it.values } shouldBe
			listOf(listOf("two\nlines", " padded ", "x"), listOf("l", "", "r"))
	}

	@Test
	fun `CRLF and a last line without a line break work, and blank lines are skipped`() {
		val (columns, rows) = read("a,d\r\n\r\n1,y\r\n\r\n\r\n2,n\n\n3,y")

		columns shouldBe listOf("a", "d")
		rows shouldBe
			listOf(UploadRow(1, 3, listOf("1", "y")), UploadRow(2, 6, listOf("2", "n")), UploadRow(3, 8, listOf("3", "y")))
	}

	@Test
	fun `a row is numbered from 1, and its line is where the record starts, the header on line 1`() {
		read("a,b\n1,\"x\ny\"\n2,z\n").second shouldBe
			listOf(UploadRow(1, 2, listOf("1", "x\ny")), UploadRow(2, 4, listOf("2", "z")))
	}

	@Test
	fun `a row with fewer values than the header is rejected with its line (registry 20)`() {
		val problem = problemOf("a,b,c\n1,\"x\ny\",3\n5,6\n")

		problem shouldBe RaggedRow(4, 2, 3)
		problem.message() shouldBe "Row 4 has 2 values, but the header has 3 columns."
		problem.code shouldBe "ragged-row"
		problem.args shouldBe listOf("4", "2", "3")
	}

	@Test
	fun `a row with more values than the header is rejected too`() {
		problemOf("a,b,c\n1,2,3\n4,5,6,7\n") shouldBe RaggedRow(3, 4, 3)
		RaggedRow(2, 1, 1).message() shouldBe "Row 2 has 1 value, but the header has 1 column."
	}

	@Test
	fun `bytes that are not UTF-8 and a NUL are rejected with their line (registry 19)`() {
		problemOf("a,b\n1,2\n3,".toByteArray() + byteArrayOf(0xC3.toByte(), 0x28)) shouldBe NotUtf8(3)
		problemOf("a,b\n1,".toByteArray() + byteArrayOf(0) + "\n".toByteArray()) shouldBe NulCharacter(2)
	}

	@Test
	fun `an unclosed quote or text after a closing quote is rejected as malformed CSV`() {
		problemOf("a,b\n1,\"2\n3,4\n") shouldBe MalformedCsv(2)
		problemOf("a,b\n1,2\n3,\"4\"x\n") shouldBe MalformedCsv(3)
		problemOf("\"a\"b,c\n1,2\n") shouldBe MalformedCsv(1)
	}

	@Test
	fun `a value too long for the parser is refused with its line`() {
		problemOf("a,b\n1,2\n3," + "x".repeat(17 * 1024 * 1024) + "\n") shouldBe MalformedCsv(3)
	}

	@Test
	fun `a file with one column is rejected, with two accepted (registry 21)`() {
		val problem = problemOf("d\ny\nn\n")

		problem shouldBe TooFewColumns(1)
		problem.code shouldBe "too-few-columns"
		problem.args shouldBe listOf("1")
		problem.message() shouldBe "The file needs at least 2 columns, but its header has 1."
		read("a,d\n1,y\n").first shouldBe listOf("a", "d")
	}

	@Test
	fun `one byte order mark at the start is dropped, any other U+FEFF is kept (registry 13)`() {
		read("\uFEFFa,d\r\n1,y\r\n2,n\r\n").let { (columns, rows) ->
			columns shouldBe listOf("a", "d")
			rows.map { it.values } shouldBe listOf(listOf("1", "y"), listOf("2", "n"))
		}
		read("\uFEFF\"a\",d\n1,y\n").first shouldBe listOf("a", "d")
		read("\uFEFF\uFEFFa,\uFEFFd\n\uFEFF1,y\n").let { (columns, rows) ->
			columns shouldBe listOf("\uFEFFa", "\uFEFFd")
			rows.single().values shouldBe listOf("\uFEFF1", "y")
		}
	}

	@Test
	fun `repeated column names are rejected, each named once (registry 11)`() {
		val one = problemOf("a,a,d\n1,2,y\n")

		one shouldBe DuplicateColumns(listOf("a"))
		one.code shouldBe "duplicate-column-names"
		one.message() shouldBe "Column names must be unique; `a` appears more than once."
		problemOf("x,y,x,d,y,x\n1,2,3,4,5,6\n") shouldBe DuplicateColumns(listOf("x", "y"))
		DuplicateColumns(listOf("x", "y")).message() shouldBe
			"Column names must be unique; `x`, `y` appear more than once."
	}

	@Test
	fun `names that differ in case or hold a dot are different names (registry 11)`() {
		read("a,A,d\n1,2,y\n").first shouldBe listOf("a", "A", "d")
		read("a.b,c,d\n1,2,y\n").first shouldBe listOf("a.b", "c", "d")
	}

	@Test
	fun `an empty file is rejected, one of blank lines only too (registry 15)`() {
		problemOf("") shouldBe EmptyFile
		problemOf("\n\r\n\n") shouldBe EmptyFile
		problemOf("\uFEFF") shouldBe EmptyFile
		EmptyFile.message() shouldBe "The file is empty."
	}

	@Test
	fun `a file without a row after its header is rejected (registry 15)`() {
		problemOf("a,b,d") shouldBe HeaderOnly
		problemOf("a,b,d\n") shouldBe HeaderOnly
		problemOf("a,b,d\n\n") shouldBe HeaderOnly
		HeaderOnly.message() shouldBe "The file has a header row but no data rows."
	}

	@Test
	fun `a header of 2,000 columns works`() {
		val names = (1..2000).map { "column $it" }
		val (columns, rows) = read(names.joinToString(",") + "\n" + (1..2000).joinToString(",") + "\n")

		columns shouldBe names
		rows.single().values.size shouldBe 2000
	}

	@Test
	fun `a table with tens of thousands of columns is read, a row too wide for it is ragged`() {
		val width = 20_000
		val header = (1..width).joinToString(",") { "g$it" }
		val row = (1..width).joinToString(",")

		val (columns, rows) = read("$header\n$row\n")
		columns.size shouldBe width
		rows.single().values.last() shouldBe "$width"

		problemOf("$header\n$row\n$row\n$row,1\n") shouldBe RaggedRow(4, width + 1, width)
	}

	@Test
	fun `a row with more values than any header can have is given up, not collected`() {
		problemOf("a,b\n1,2\n" + ",".repeat(2 * HEADER_LIMIT) + "\n") shouldBe MalformedCsv(3)
	}

	@Test
	fun `a header longer than the limit is rejected`() {
		val header = (1..100).joinToString(",") { "column$it" }

		shouldThrow<UploadRejected> { UploadReader.open(stream("$header\n1\n"), headerLimit = 64) }.problem shouldBe
			HeaderTooLong(64)
		HeaderTooLong(64).message() shouldBe "The header row is longer than 64 bytes."
	}

	@Test
	fun `a row longer than the header limit does not count against the header`() {
		val value = "x".repeat(200)

		UploadReader.open(stream("a,b\n1,$value\n"), headerLimit = 64).use { it.rows().single().values } shouldBe
			listOf("1", value)
	}

	@Test
	fun `a failure to read the input is passed on, not reported as a problem of the file`() {
		val failing = SequenceInputStream(stream("a,b\n1,2\n"), Failing())

		shouldThrow<IOException> { UploadReader.open(failing, headerLimit = 8).use { it.rows().count() } }.message shouldBe
			"disk gone"
	}

	@Test
	@Timeout(value = 10, unit = TimeUnit.SECONDS)
	fun `rows are read lazily, so the first row of a 10 GB upload comes at once`() {
		UploadReader.open(TenGigabytes(), HEADER_LIMIT).use { table ->
			table.columns shouldBe listOf("a", "b")
			table.rows().first() shouldBe UploadRow(1, 2, listOf("1", "2"))
		}
	}

	private fun read(text: String): Pair<List<String>, List<UploadRow>> = read(text.toByteArray())

	private fun read(bytes: ByteArray): Pair<List<String>, List<UploadRow>> =
		UploadReader.open(ByteArrayInputStream(bytes), HEADER_LIMIT).use { it.columns to it.rows().toList() }

	private fun problemOf(text: String): UploadProblem = problemOf(text.toByteArray())

	private fun problemOf(bytes: ByteArray): UploadProblem = shouldThrow<UploadRejected> { read(bytes) }.problem

	private fun stream(text: String): InputStream = ByteArrayInputStream(text.toByteArray())

	private class Failing : InputStream() {
		override fun read(): Int = throw IOException("disk gone")
	}

	/** `a,b` and then `1,2` lines up to 10 GB, made up as it is read. */
	private class TenGigabytes : InputStream() {
		private val header = "a,b\n".toByteArray()
		private val line = "1,2\n".toByteArray()
		private var position = 0L

		override fun read(): Int {
			if (position >= SIZE) return -1
			val b =
				if (position <
					header.size
				) {
					header[position.toInt()]
				} else {
					line[((position - header.size) % line.size).toInt()]
				}
			position++
			return b.toInt() and BYTE
		}

		companion object {
			const val SIZE = 10L * 1024 * 1024 * 1024
			const val BYTE = 0xFF
		}
	}

	companion object {
		const val HEADER_LIMIT = 1024 * 1024
	}
}
