package org.kduda.greedy.app.datasets

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class HeaderChecksTest {
	@Test
	fun `the header is known once a second record starts`() {
		firstRecord("a,\"b\nc\"\n1") shouldBe listOf("a", "b\nc")
		firstRecord("a,b\r\n\r\n\"unfinished") shouldBe listOf("a", "b")
		firstRecord("a,b\n\"1\"x") shouldBe listOf("a", "b")
	}

	@Test
	fun `more bytes are needed while the header may go on`() {
		firstRecord("") shouldBe null
		firstRecord("a,b") shouldBe null
		firstRecord("a,\"b\n1,2\n") shouldBe null
		firstRecord("a,b\n") shouldBe null
	}

	@Test
	fun `a complete input must have a header and a row (registry 15)`() {
		firstRecord("a,b\n1,2", complete = true) shouldBe listOf("a", "b")
		shouldThrow<UploadRejected> { firstRecord("a,b,d\n", complete = true) }.problem shouldBe HeaderOnly
		shouldThrow<UploadRejected> { firstRecord("", complete = true) }.problem shouldBe EmptyFile
	}

	@Test
	fun `a header still open at the limit is too long`() {
		shouldThrow<UploadRejected> { firstRecord("a,b,c,d", limit = 7) }.problem shouldBe HeaderTooLong(7)
		firstRecord("a,b\n1,2", limit = 7) shouldBe listOf("a", "b")
	}

	@Test
	fun `a header that is not CSV is rejected`() {
		shouldThrow<UploadRejected> { firstRecord("\"a\"b,c\n1,2\n") }.problem shouldBe MalformedCsv(1)
	}

	@Test
	fun `a byte order mark is not part of the header (registry 13)`() {
		firstRecord("\uFEFF\"a\",b\n1,2") shouldBe listOf("a", "b")
	}

	@Test
	fun `names that are not UTF-8 are refused as such, not as duplicates`() {
		// ś and ć as Windows-1250 writes them; read leniently, both become U+FFFD
		val windows1250 =
			byteArrayOf(0x9C.toByte()) + ",".toByteArray() + byteArrayOf(0xE6.toByte()) + ",d\n1,2,3\n".toByteArray()

		for (complete in listOf(true, false)) {
			shouldThrow<UploadRejected> { HeaderChecks.firstRecord(windows1250, complete, 1024) }.problem shouldBe NotUtf8(1)
		}
	}

	@Test
	fun `a character cut off at the end of what has arrived is not an error yet`() {
		HeaderChecks.firstRecord("a,ą".toByteArray().dropLast(1).toByteArray(), complete = false, 1024) shouldBe null
		shouldThrow<UploadRejected> {
			HeaderChecks.firstRecord("a,ą".toByteArray().dropLast(1).toByteArray(), complete = true, 1024)
		}.problem shouldBe NotUtf8(1)
	}

	@Test
	fun `the replacement character itself may be part of a name`() {
		firstRecord("a\uFFFD,b\n1,2") shouldBe listOf("a\uFFFD", "b")
	}

	@Test
	fun `a name that is there twice is refused, as are several columns without one (registry 11)`() {
		problemOf("a", "b", "a") shouldBe DuplicateColumns(listOf("a"))
		problemOf("a", "", "", "b") shouldBe UnnamedColumns(2, listOf(2, 3))
		problemOf("a", "a", "", "") shouldBe UnnamedColumns(2, listOf(3, 4))
		problemOf("a", "", "", "", "", "") shouldBe UnnamedColumns(5, listOf(2, 3, 4))
		HeaderChecks.validate(listOf("a", "", "b"))
	}

	private fun problemOf(vararg columns: String) =
		shouldThrow<UploadRejected> { HeaderChecks.validate(columns.toList()) }.problem

	private fun firstRecord(
		text: String,
		complete: Boolean = false,
		limit: Int = 1024,
	): List<String>? = HeaderChecks.firstRecord(text.toByteArray(), complete, limit)
}
