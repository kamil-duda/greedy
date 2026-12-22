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

	private fun firstRecord(
		text: String,
		complete: Boolean = false,
		limit: Int = 1024,
	): List<String>? = HeaderChecks.firstRecord(text.toByteArray(), complete, limit)
}
