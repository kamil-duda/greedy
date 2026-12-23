package org.kduda.greedy.app.web

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.export.Condition
import org.kduda.greedy.app.export.Position
import org.kduda.greedy.app.export.Rule
import org.kduda.greedy.app.export.RuleListing
import org.kduda.greedy.app.export.RulePage
import org.kduda.greedy.app.export.RuleQuery
import org.kduda.greedy.app.export.RuleSort
import org.kduda.greedy.app.runs.RunStatistics
import org.kduda.greedy.app.runs.testDataset
import org.kduda.greedy.app.runs.testRun
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException

class RuleTablesTest {
	private val listing = mockk<RuleListing>()
	private val tables = RuleTables(listing)
	private val dataset =
		testDataset(DatasetId(1), OwnerId(1), DatasetStatus.READY).copy(columns = listOf("a", "x".repeat(201), "d"))
	private val run = testRun(1)
	private val statistics = listOf(0, 2).map { RunStatistics(it, 1, 1, 1, 1, 1, 1, 1) }

	private fun table(
		address: RuleAddress = RuleAddress(),
		next: Position? = null,
		vararg rules: Rule,
	): Pair<RuleTable, RuleQuery> {
		val asked = slot<RuleQuery>()
		every { listing.page(run.owner, run.id, any(), capture(asked)) } returns RulePage(rules.toList(), next)
		return tables.of(run, dataset, statistics, address) to asked.captured
	}

	@Test
	fun `an address without anything asks for the rules that cover most`() {
		val (table, query) = table(next = Position(7, 3))

		query shouldBe RuleQuery(RuleSort.COVERAGE)
		table.byCoverage shouldBe null
		table.byLength shouldBe "/results/${run.key}?sort=length"
		table.next shouldBe "/results/${run.key}?after=7.3"
		table.first shouldBe null
		table.isFiltered shouldBe false
	}

	@Test
	fun `what was chosen is kept from page to page, but not the place`() {
		val address = RuleAddress(sort = "length", column = 2, text = " a & b=%? ", after = "4.12")

		val (table, query) = table(address, Position(5, 1))

		query shouldBe RuleQuery(RuleSort.LENGTH, 2, "a & b=%?", Position(4, 12))
		val kept = "column=2&text=a%20%26%20b%3D%25%3F"
		table.next shouldBe "/results/${run.key}?sort=length&$kept&after=5.1"
		table.first shouldBe "/results/${run.key}?sort=length&$kept"
		table.byCoverage shouldBe "/results/${run.key}?$kept"
		table.byLength shouldBe null
		table.isFiltered shouldBe true
		table.text shouldBe "a & b=%?"
	}

	@Test
	fun `a text nobody can type is not looked for`() {
		table(RuleAddress(text = " \u0000\n")).second.text shouldBe null
		table(RuleAddress(text = "a\u0000b" + "c".repeat(500))).second.text shouldBe "ab" + "c".repeat(198)
	}

	@ParameterizedTest
	@ValueSource(strings = ["x", "1", "1.2.3", "-1.2", "1.99999999999999999999", "", "1. 2"])
	fun `a place that is none is a bad request`(after: String) {
		shouldThrow<ResponseStatusException> { table(RuleAddress(after = after)) }.statusCode shouldBe HttpStatus.BAD_REQUEST
	}

	@Test
	fun `an unknown order is a bad request`() {
		shouldThrow<ResponseStatusException> { table(RuleAddress(sort = "id")) }.statusCode shouldBe HttpStatus.BAD_REQUEST
	}

	@Test
	fun `only columns with rules can be chosen, and none when there is one`() {
		table().first.columns.map { it.index to it.name.text } shouldBe listOf(0 to "a", 2 to "d")
		table(RuleAddress(column = 2)).first.columns.map { it.isChosen } shouldBe listOf(false, true)

		every { listing.page(any(), any(), any(), any()) } returns RulePage(emptyList(), null)
		tables.of(run, dataset, statistics.take(1), RuleAddress()).columns.shouldBeEmpty()
	}

	@Test
	fun `a rule has its cells, and a long text is cut between letters`() {
		val smiles = "\uD83D\uDE00".repeat(201)
		val rule = Rule("d", listOf(Condition("a", ""), Condition("x".repeat(201), smiles)), "y".repeat(200), 1234)

		val line = table(rules = arrayOf(rule)).first.lines.single()

		line.coverage shouldBe "1,234"
		line.length shouldBe "2"
		line.decision.column.text shouldBe "d"
		line.decision.value.run { text to whole } shouldBe ("y".repeat(200) to null)
		line.conditions
			.first()
			.value.text shouldBe ""
		line.conditions
			.last()
			.column.text shouldBe "x".repeat(200) + "…"
		line.conditions
			.last()
			.value
			.run { text to whole } shouldBe ("\uD83D\uDE00".repeat(200) + "…" to smiles)
	}
}
