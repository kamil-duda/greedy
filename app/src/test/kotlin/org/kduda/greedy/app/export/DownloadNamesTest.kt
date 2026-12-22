package org.kduda.greedy.app.export

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import org.springframework.http.ContentDisposition

class DownloadNamesTest {
	private val long = "n".repeat(300) + ".csv"
	private val names =
		mapOf(
			"../../etc/passwd" to ".._.._etc_passwd",
			"C:\\temp\\x.csv" to "C:_temp_x.csv",
			"a\"b.csv" to "a_b.csv",
			"a\r\nb.csv" to "a__b.csv",
			"tab\tnul\u0000del\u007F.csv" to "tab_nul_del_.csv",
			"żółw.csv" to "żółw.csv",
			"it's 100% ok; really.csv" to "it's 100% ok; really.csv",
			long to long,
			"upload" to "upload",
		)

	@Test
	fun `separators, quotes and control characters become underscores, everything else stays`() {
		for ((name, safe) in names) withClue(name) { DownloadNames.safe(name) shouldBe safe }
	}

	@Test
	fun `the header parses back to the name and stays one line`() {
		for (safe in names.values) {
			withClue(safe) {
				val header = DownloadNames.contentDisposition(safe)
				header shouldStartWith "attachment;"
				header shouldNotContain "\r"
				header shouldNotContain "\n"
				ContentDisposition.parse(header).filename shouldBe safe
			}
		}
	}

	@Test
	fun `letters outside ASCII are kept for browsers that read the encoded name`() {
		DownloadNames.contentDisposition("żółw.csv") shouldContain "filename*=UTF-8''%C5%BC%C3%B3%C5%82w.csv"
	}
}
