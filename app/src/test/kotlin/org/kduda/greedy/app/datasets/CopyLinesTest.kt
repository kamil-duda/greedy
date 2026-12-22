package org.kduda.greedy.app.datasets

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CopyLinesTest {
	@Test
	fun `values that mean something to COPY or to an array literal reach PostgreSQL as text`() {
		val values = listOf("", "NULL", "\\N", "a,b", "{x}", "say \"hi\"", "back\\slash", "line\nbreak", "ł'")

		CopyLines.line(7, 1, values) shouldBe
			"7,1,\"{\"\"\"\",\"\"NULL\"\",\"\"\\\\N\"\",\"\"a,b\"\",\"\"{x}\"\",\"\"say \\\"\"hi\\\"\"\"\"," +
			"\"\"back\\\\slash\"\",\"\"line\nbreak\"\",\"\"ł'\"\"}\"\n"
	}

	@Test
	fun `a row of one value and an empty row are literals too`() {
		CopyLines.line(12, 345, listOf("y")) shouldBe "12,345,\"{\"\"y\"\"}\"\n"
		CopyLines.line(1, 2, emptyList()) shouldBe "1,2,\"{}\"\n"
	}
}
