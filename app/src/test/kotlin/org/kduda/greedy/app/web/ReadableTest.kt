package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.Instant

class ReadableTest {
	@ParameterizedTest
	@CsvSource(
		"0,0 bytes",
		"1,1 byte",
		"1023,1023 bytes",
		"1024,1.0 KB",
		"1048524,1023.9 KB",
		"1048525,1.0 MB",
		"1572864,1.5 MB",
		"4294967296,4.0 GB",
		"5497558138880,5120.0 GB",
	)
	fun `a size is in the unit that keeps it short`(
		bytes: Long,
		text: String,
	) {
		Readable.size(bytes) shouldBe text
	}

	@Test
	fun `numbers and times`() {
		Readable.number(1_234_567) shouldBe "1,234,567"
		Readable.range(1, 1000, 1500, 3) shouldBe "1 – 1,000, 500.0"
		Readable.time(Instant.EPOCH) shouldMatch "19(69|70)-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}"
	}
}
