package org.kduda.greedy.app.web

import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.export.Position
import org.kduda.greedy.app.export.Rule
import org.kduda.greedy.app.export.RuleListing
import org.kduda.greedy.app.export.RuleQuery
import org.kduda.greedy.app.export.RuleSort
import org.kduda.greedy.app.runs.Run
import org.kduda.greedy.app.runs.RunStatistics
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.util.UriComponentsBuilder
import java.util.UUID

/** What the address of a result says about its rules. All of it is optional. */
data class RuleAddress(
	val sort: String? = null,
	val column: Int? = null,
	val text: String? = null,
	val after: String? = null,
) {
	/** @throws ResponseStatusException 400 for what no page of the app links to */
	fun query() =
		RuleQuery(
			sort =
				if (sort == null) {
					RuleSort.COVERAGE
				} else {
					RuleSort.entries.firstOrNull { it.code() == sort } ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST)
				},
			column = column,
			text =
				text
					?.filterNot(Char::isISOControl)
					?.trim()
					?.take(LONGEST_TEXT)
					?.ifEmpty { null },
			after = after?.let { Position.parse(it) ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST) },
		)

	companion object {
		/** The most letters of a text to look for. */
		const val LONGEST_TEXT = 200

		private fun RuleSort.code() = name.lowercase()

		/** The address of the rules that [query] asks for, in the result [key]. */
		fun of(
			key: UUID,
			query: RuleQuery,
		): String {
			val address = UriComponentsBuilder.fromPath("/results/$key")
			if (query.sort != RuleSort.COVERAGE) address.queryParam("sort", query.sort.code())
			query.column?.let { address.queryParam("column", it) }
			query.text?.let { address.queryParam("text", "{text}") }
			query.after?.let { address.queryParam("after", it) }
			return address.encode().buildAndExpand(mapOf("text" to query.text)).toUriString()
		}
	}
}

/** A text from a file, or its beginning when it is long; then [whole] is all of it. */
class Excerpt private constructor(
	val text: String,
	val whole: String?,
) {
	companion object {
		private const val LETTERS = 200

		fun of(
			text: String,
			letters: Int = LETTERS,
		): Excerpt =
			if (text.codePointCount(0, text.length) <= letters) {
				Excerpt(text, null)
			} else {
				Excerpt(text.take(text.offsetByCodePoints(0, letters)) + "…", text)
			}
	}
}

/** A column and its value: a condition of a rule, or what the rule decides. */
class Cell(
	column: String,
	value: String,
) {
	val column = Excerpt.of(column)
	val value = Excerpt.of(value)
}

class RuleLine(
	val conditions: List<Cell>,
	val decision: Cell,
	val coverage: String,
	val length: String,
) {
	companion object {
		fun of(rule: Rule) =
			RuleLine(
				conditions = rule.conditions.map { Cell(it.attribute, it.value) },
				decision = Cell(rule.decisionAttribute, rule.decision),
				coverage = Readable.number(rule.support),
				length = Readable.number(rule.conditions.size.toLong()),
			)
	}
}

/** A column that rules can be listed for. */
class ColumnOption(
	val index: Int,
	val name: Excerpt,
	val isChosen: Boolean,
)

/** Some rules of a result, and the addresses of the others. An address is null when it would lead to the same. */
data class RuleTable(
	val lines: List<RuleLine>,
	val columns: List<ColumnOption>,
	/** What is looked for in the values. */
	val text: String,
	/** Some rules may be left out. */
	val isFiltered: Boolean,
	val byCoverage: String?,
	val byLength: String?,
	val all: String,
	val first: String?,
	val next: String?,
)

/** The rules of results as tables. */
@Component
class RuleTables(
	private val listing: RuleListing,
) {
	/** The rules that [address] asks for, of [run], which found those in [statistics] in [dataset]. */
	fun of(
		run: Run,
		dataset: Dataset,
		statistics: List<RunStatistics>,
		address: RuleAddress,
	): RuleTable {
		val query = address.query()
		val names = checkNotNull(dataset.columns)
		val page = listing.page(run.owner, run.id, names, query)
		val start = query.copy(after = null)
		val link = { other: RuleQuery -> RuleAddress.of(run.key, other) }
		return RuleTable(
			lines = page.rules.map(RuleLine::of),
			columns =
				statistics
					.map { it.decisionAttribute }
					.map { ColumnOption(it, Excerpt.of(names[it]), isChosen = it == query.column) }
					.takeIf { it.size > 1 }
					.orEmpty(),
			text = query.text.orEmpty(),
			isFiltered = query.column != null || query.text != null,
			byCoverage = if (query.sort == RuleSort.COVERAGE) null else link(start.copy(sort = RuleSort.COVERAGE)),
			byLength = if (query.sort == RuleSort.LENGTH) null else link(start.copy(sort = RuleSort.LENGTH)),
			all = link(RuleQuery(query.sort)),
			first = if (query.after == null) null else link(start),
			next = page.next?.let { link(query.copy(after = it)) },
		)
	}
}
