package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldContainInOrder
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.export.Condition
import org.kduda.greedy.app.export.Position
import org.kduda.greedy.app.export.Rule
import org.kduda.greedy.app.export.RulePage
import org.kduda.greedy.app.runs.RunStatistics
import org.kduda.greedy.app.runs.RunStatus
import org.kduda.greedy.rules.Mode

class ResultControllerTest : PageTest() {
	private fun succeeded(statistics: List<RunStatistics>) {
		known(run.copy(status = RunStatus.SUCCEEDED))
		every { runs.statistics(ewa.id, run.id) } returns statistics
	}

	@Test
	fun `a result shows its rules in numbers and the ways to save them`() {
		succeeded(listOf(RunStatistics(1, 1200, 1, 3000, 6000, 1, 4, 1800)))

		val page = page("/results/${run.key}")

		for (part in listOf("Done: 1,200 rules found", "1 – 3,000, 5.0", "1 – 4, 1.5", "/files/${file.key}")) {
			page shouldContain
				part
		}
		for (format in listOf("csv", "csvm", "rul", "rses")) page shouldContain "/results/${run.key}/download?format=$format"
		page shouldNotContain "/stop"
		// the numbers may have a row for each of thousands of columns, so they come after the rules
		page.shouldContainInOrder("""id="state"""", """id="formats"""", """id="rules"""", """id="numbers"""")
		InternalWords.shouldNotBeIn(page)
	}

	@Test
	fun `the rules are on the page, and a wrong address is refused`() {
		succeeded(listOf(RunStatistics(1, 1, 1, 1, 1, 1, 1, 1)))
		val rule = Rule("d", listOf(Condition("a", "red"), Condition("b", "")), "<yes>", 3000)
		every { listing.page(ewa.id, run.id, listOf("a", "d"), any()) } returns RulePage(listOf(rule), Position(3000, 9))

		val page = page("/results/${run.key}")

		for (part in listOf("red", "(missing)", "&lt;yes&gt;", "3,000", "/results/${run.key}?after=3000.9")) {
			page shouldContain
				part
		}
		InternalWords.shouldNotBeIn(page)
		for (wrong in listOf("after=x", "sort=x", "column=x")) get("/results/${run.key}?$wrong").response.status shouldBe 400
	}

	@Test
	fun `a column without a name is not taken for a missing value`() {
		known(file.copy(columns = listOf("", "d")))
		known(run.copy(status = RunStatus.SUCCEEDED, mode = Mode.INFORMATION_SYSTEM))
		every { runs.statistics(ewa.id, run.id) } returns (0..1).map { RunStatistics(it, 1, 1, 1, 1, 1, 1, 1) }
		val rule = Rule("d", listOf(Condition("", "17")), "yes", 1)
		every { listing.page(ewa.id, run.id, listOf("", "d"), any()) } returns RulePage(listOf(rule), null)

		val page = page("/results/${run.key}")

		// in the list of columns, in the rule and in the table of numbers
		Regex.fromLiteral("(no name)").findAll(page).count() shouldBe 3
		page shouldNotContain "(missing)"
		page("/files/${file.key}") shouldContain ">(no name)</li>"
	}

	@Test
	fun `a result without rules has nothing to save`() {
		succeeded(emptyList())

		val page = page("/results/${run.key}")

		page shouldContain "Done: no rules found"
		page shouldNotContain "/download"
	}

	@ParameterizedTest
	@EnumSource(RunStatus::class, names = ["QUEUED", "RUNNING"])
	fun `a search that waits or is going can be stopped`(status: RunStatus) {
		known(run.copy(status = status))
		page("/results/${run.key}") shouldContain "/results/${run.key}/stop"

		val answer = post("/results/${run.key}/stop")

		answer.response.status shouldBe 303
		answer.response.redirectedUrl shouldBe "/results/${run.key}"
		answer.flashMap["stopping"] shouldBe true
		verify { requests.stop(ewa.id, run.id) }
	}

	@Test
	fun `a search that was stopped or failed says so`() {
		known(run.copy(status = RunStatus.CANCELLED))
		page("/results/${run.key}") shouldContain "Stopped"

		known(run.copy(status = RunStatus.FAILED, errorCode = "internal"))
		page("/results/${run.key}").run {
			this shouldContain "Something went wrong on our side"
			this shouldNotContain "internal"
			this shouldNotContain "/stop"
		}
	}

	@Test
	fun `a result whose file is on its way out is not found`() {
		every { datasets.find(ewa.id, file.id) } returnsMany listOf(file.copy(status = DatasetStatus.DELETING), null)

		get("/results/${run.key}").response.status shouldBe 404
		get("/results/${run.key}").response.status shouldBe 404
	}

	@ParameterizedTest
	@ValueSource(strings = ["5", "x", "00000000-0000-0000-0000-000000000000"])
	fun `a key that is none of the user's results is not found`(key: String) {
		get("/results/$key").response.status shouldBe 404
		get("/results/$key/download?format=csv").response.status shouldBe 404
		post("/results/$key/stop").response.status shouldBe 404
	}

	@Test
	fun `a download needs a format, and a result`() {
		get("/results/${run.key}/download?format=xls").response.status shouldBe 400
		get("/results/${run.key}/download").response.status shouldBe 400
		get("/results/${run.key}/download?format=csv").response.status shouldBe 404
	}
}
