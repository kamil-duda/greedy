package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldContainInOrder
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.kduda.greedy.app.runs.Run
import org.kduda.greedy.app.runs.RunStatistics
import org.kduda.greedy.app.runs.RunStatus
import org.kduda.greedy.app.runs.testRun
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode

class CompareControllerTest : PageTest() {
	private val address = "/files/${file.key}/compare"

	private fun found(
		id: Long,
		heuristic: Heuristic,
		vararg statistics: RunStatistics,
		mode: Mode = Mode.DECISION_TABLE,
	): Run {
		val run =
			testRun(id).copy(
				owner = ewa.id,
				dataset = file.id,
				status = RunStatus.SUCCEEDED,
				mode = mode,
				heuristic = heuristic,
			)
		every { runs.statistics(ewa.id, run.id) } returns statistics.toList()
		return run
	}

	private fun results(vararg all: Run) {
		every { runs.all(ewa.id) } returns all.toList()
	}

	/** Rules for one column: how many, and their coverage and length altogether. */
	private fun column(
		rules: Long,
		coverage: Long,
		length: Long,
	) = RunStatistics(0, rules, 1, coverage, coverage, 1, length, length)

	@Test
	fun `averages weigh every rule the same, over several columns too`() {
		results(
			found(1, Heuristic.M, column(1, 10, 1), column(3, 10, 11)),
			found(2, Heuristic.LOG, column(1200, 1200, 2400)),
		)

		val page = page(address)

		// (10 + 10) / 4 and (1 + 11) / 4, not the average of the columns' averages
		page.shouldContainInOrder(">M<", ">4<", ">3.0<", ">5.0<", ">log<", ">1,200<", ">2.0<", ">1.0<")
		// on scales that start at zero, up to the largest
		page.shouldContainInOrder("""value="3.0" max="3.0"""", """value="5.0" max="5.0"""")
		page.shouldContainInOrder("""value="2.0" max="3.0"""", """value="1.0" max="5.0"""")
		page shouldNotContain "Only one result"
		InternalWords.shouldNotBeIn(page)
	}

	@Test
	fun `a result without rules is listed as such`() {
		results(found(1, Heuristic.M), found(2, Heuristic.RM, column(1, 1, 1)))

		page(address).shouldContainInOrder(">M<", "no rules found", ">RM<", ">1<")
	}

	@Test
	fun `of the same search only the newest result is listed`() {
		val newest = found(3, Heuristic.M, column(1, 1, 1))
		results(newest, found(2, Heuristic.M, column(1, 1, 1)))

		val page = page(address)

		page.split("/results/${newest.key}").size shouldBe 2
		page.split(">M<").size shouldBe 2
	}

	@Test
	fun `a single result has nothing to be compared with, and results of other kinds are apart`() {
		results(
			found(1, Heuristic.M, column(1, 1, 1)),
			found(2, Heuristic.M, column(1, 1, 1), mode = Mode.INFORMATION_SYSTEM),
			found(3, Heuristic.LOG, column(1, 1, 1), mode = Mode.INFORMATION_SYSTEM),
		)

		page(
			address,
		).shouldContainInOrder("Predict the last column", "Only one result", "Find rules for every column", ">M<", ">log<")
	}

	@Test
	fun `without a finished result the page says so`() {
		val gone = Heuristic.RM
		results(run, found(1, gone).copy(status = RunStatus.CANCELLED))

		page(address) shouldContain "Nothing to compare yet"
	}

	@Test
	fun `a file leads to the comparison once there is something to compare`() {
		val first = found(1, Heuristic.M, column(1, 1, 1))
		results(first, found(2, Heuristic.LOG, column(1, 1, 1), mode = Mode.INFORMATION_SYSTEM), run)
		page("/files/${file.key}") shouldNotContain address

		results(first, found(2, Heuristic.LOG, column(1, 1, 1)))
		page("/files/${file.key}") shouldContain address
	}

	@ParameterizedTest
	@ValueSource(strings = ["5", "00000000-0000-0000-0000-000000000000"])
	fun `a key that is none of the user's files is not found`(key: String) {
		get("/files/$key/compare").response.status shouldBe 404
	}
}
