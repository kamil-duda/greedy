package org.kduda.greedy.app.datasets

import io.kotest.matchers.shouldBe
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class SourceFormatTest {
	@ParameterizedTest
	@CsvSource("x.tab,TAB", "X.TAB,TAB", ".tab,TAB", "x.csv,CSV", "x.tab.csv,CSV", "tab,CSV", "upload,CSV")
	fun `a file is one of RSES by the end of its name`(
		name: String,
		format: SourceFormat,
	) {
		SourceFormat.of(name) shouldBe format
	}
}
