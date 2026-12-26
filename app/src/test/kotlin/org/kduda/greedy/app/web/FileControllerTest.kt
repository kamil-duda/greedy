package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.runs.NewRun
import org.kduda.greedy.app.runs.RunStatus
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import java.util.UUID

class FileControllerTest : PageTest() {
	@Test
	fun `the page of files lists them with their state and results`() {
		known(run.copy(status = RunStatus.SUCCEEDED))
		every { runs.ruleCounts(ewa.id) } returns mapOf(run.id to 42)

		val page = page("/files")

		for (part in listOf(file.name, "Ready", "Done: 42 rules found", "/files/${file.key}", "/results/${run.key}")) {
			page shouldContain part
		}
		InternalWords.shouldNotBeIn(page)
	}

	@Test
	fun `the first page has all it takes to find rules, and its script all it says`() {
		val page = page("/")

		for (code in listOf("dt", "is", "m", "rm", "maxCov", "poly", "log")) page shouldContain "value=\"$code\""
		page shouldContain "data-search=\"/files/KEY/results\""
		page shouldContain "data-largest=\"4294967296\""
		page shouldContain "data-too-large=\"The file is too large. A file may take 4 GB at most.\""
		page shouldContain "data-sending=\"Sent: {0}%, time left: {1}\""
		InternalWords.shouldNotBeIn(page)
		Regex("data-[a-z-]+=\"([^\"]*)\"").findAll(page).forEach { InternalWords.shouldNotBeIn(it.groupValues[1]) }
	}

	@Test
	fun `what the script finds wrong with a file is told as the server tells it`() {
		get("/files/problem?code=ragged-row&args=3&args=1&args=2").response.run {
			contentAsString shouldBe "Row 3 has 1 value, but the header has 2 columns."
			contentType shouldBe "text/plain;charset=UTF-8"
		}
		get("/files/problem?code=duplicate-column-names&args=a,b&args=<b>").response.contentAsString shouldBe
			"Column names must be unique, but “a,b”, “<b>” appear more than once."
		get("/files/problem?code=duplicate-column-names&count=5&args=a&args=b&args=c").response.contentAsString shouldBe
			"Column names must be unique, but “a”, “b”, “c” and 2 more appear more than once."
		get("/files/problem?code=unnamed-columns&count=4&args=5&args=2&args=3&args=4").response.contentAsString shouldBe
			"5 columns have no name: 2, 3, 4 and 2 more. Name them or delete them."
		get("/files/problem?code=duplicate-column-names&count=1&args=a&args=b").response.status shouldBe 404
		get("/files/problem?code=unnamed-columns&args=x").response.status shouldBe 404
		get("/files/problem?code=unnamed-columns").response.status shouldBe 404
		get("/files/problem?code=none").response.status shouldBe 404
		get("/files/problem?code=ragged-row&args=x&args=y&args=z").response.status shouldBe 404
		get("/files/problem").response.status shouldBe 400
	}

	@Test
	fun `someone without files is told so`() {
		every { datasets.all(ewa.id) } returns emptyList()
		every { runs.all(ewa.id) } returns emptyList()

		page("/files") shouldContain "You have no files yet."
	}

	@Test
	fun `a file shows what is in it, what can be looked for and what was found`() {
		val page = page("/files/${file.key}")

		page shouldContain "Rows: 2, columns: 2."
		for (code in listOf("dt", "is", "m", "rm", "maxCov", "poly", "log")) page shouldContain "value=\"$code\""
		Regex("""value="(\w+)"[^>]* checked""").findAll(page).map { it.groupValues[1] }.toList() shouldBe listOf("dt", "m")
		page shouldContain "/files/${file.key}/original"
		page shouldContain "Reading your data"
		InternalWords.shouldNotBeIn(page)
	}

	@Test
	fun `rules can be looked for while the file is arriving, not once it was refused`() {
		known(file.copy(status = DatasetStatus.UPLOADING, columns = null, rowCount = null))
		page("/files/${file.key}").run {
			this shouldContain "Arriving"
			this shouldContain "/files/${file.key}/results"
			this shouldNotContain "/original"
		}

		known(
			file.copy(
				status = DatasetStatus.FAILED,
				columns = null,
				errorCode = "ragged-row",
				errorArgs = listOf("17", "5", "6"),
			),
		)
		page("/files/${file.key}").run {
			this shouldContain "Row 17 has 5 values, but the header has 6 columns."
			this shouldNotContain "/files/${file.key}/results"
			InternalWords.shouldNotBeIn(this)
		}
	}

	@Test
	fun `hostile names are text, not markup`() {
		val names = listOf("<script>alert(1)</script>", "\"><img src=x>", "\${7*7}", "__\${7*7}__")
		known(file.copy(name = names[0], columns = names))

		for (path in listOf("/", "/files", "/files/${file.key}", "/results/${run.key}")) {
			val page = page(path)
			page shouldNotContain "<script>"
			page shouldNotContain "<img"
		}
		val columns = page("/files/${file.key}")
		for (text in listOf("&quot;&gt;&lt;img src=x&gt;", names[2], names[3])) columns shouldContain ">$text</li>"
	}

	@Test
	fun `a search leads to its result`() {
		val key = UUID.randomUUID()
		every { requests.submit(ewa.id, file.id, Mode.INFORMATION_SYSTEM, Heuristic.MAX_COV) } returns NewRun(run.id, key)

		val answer = post("/files/${file.key}/results", "mode" to "is", "heuristic" to "maxCov").response

		answer.status shouldBe 303
		answer.redirectedUrl shouldBe "/results/$key"
	}

	@Test
	fun `a search too many leads back to the file with the reason`() {
		every { requests.submit(any(), any(), any(), any()) } throws LimitReached(Limit.WAITING_SEARCHES, "5")

		val answer = post("/files/${file.key}/results", "mode" to "dt", "heuristic" to "m")

		answer.response.status shouldBe 303
		answer.response.redirectedUrl shouldBe "/files/${file.key}"
		("${answer.flashMap["problem"]}") shouldContain "You have 5 searches waiting"
	}

	@Test
	fun `a search that cannot be is refused by its status`() {
		val path = "/files/${file.key}/results"
		post(path, "mode" to "x", "heuristic" to "m").response.status shouldBe 400
		post(path, "mode" to "dt", "heuristic" to "M").response.status shouldBe 400
		post(path, "mode" to "dt").response.status shouldBe 400
		verify(exactly = 0) { requests.submit(any(), any(), any(), any()) }
	}

	@Test
	fun `a search in a file that was refused meanwhile leads to the file, which says why`() {
		every { requests.submit(any(), any(), any(), any()) } throws NotReady()

		val answer = post("/files/${file.key}/results", "mode" to "dt", "heuristic" to "m").response

		answer.status shouldBe 303
		answer.redirectedUrl shouldBe "/files/${file.key}"
	}

	@Test
	fun `a file is deleted`() {
		every { deletion.request(ewa.id, file.id) } returnsMany listOf(true, false)

		val answer = post("/files/${file.key}/delete").response
		answer.status shouldBe 303
		answer.redirectedUrl shouldBe "/files"
		// it went meanwhile
		post("/files/${file.key}/delete").response.status shouldBe 404
	}

	@ParameterizedTest
	@ValueSource(strings = ["7", "x", "00000000-0000-0000-0000-000000000000", "%00", "-"])
	fun `a key that is none of the user's files is not found`(key: String) {
		get("/files/$key").response.status shouldBe if (key == "%00") 400 else 404
		if (key == "%00") return
		get("/files/$key/original").response.status shouldBe 404
		post("/files/$key/results", "mode" to "dt", "heuristic" to "m").response.status shouldBe 404
		post("/files/$key/delete").response.status shouldBe 404
	}
}
