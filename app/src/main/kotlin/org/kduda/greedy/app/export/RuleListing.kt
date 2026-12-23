package org.kduda.greedy.app.export

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository

/** What the rules of a result are ordered by: the most coverage first, or the fewest conditions. */
enum class RuleSort {
	COVERAGE,
	LENGTH,
}

/** The end of a page: what its last rule is sorted by, and the rule's id. */
data class Position(
	val value: Long,
	val id: Long,
) {
	override fun toString() = "$value.$id"

	companion object {
		private val FORMAT = Regex("""(\d{1,18})\.(\d{1,18})""")

		/** The position written as [text], or null when it is none. */
		fun parse(text: String): Position? =
			FORMAT.matchEntire(text)?.destructured?.let { (value, id) -> Position(value.toLong(), id.toLong()) }
	}
}

/** Which rules to list. */
data class RuleQuery(
	val sort: RuleSort = RuleSort.COVERAGE,
	/** Only rules that decide this column, counted from 0. */
	val column: Int? = null,
	/** Only rules with this text in the decision or in the value of a condition, whatever the case of the letters. */
	val text: String? = null,
	/** Only rules after the page that ended here. */
	val after: Position? = null,
)

/** Some rules in their order, and where the next page begins, or null when these were the last. */
class RulePage(
	val rules: List<Rule>,
	val next: Position?,
)

/** The rules of a result a page at a time. However many there are, a page costs about the same. */
@Repository
@CoveredByIntegrationTests
class RuleListing(
	private val jdbc: NamedParameterJdbcTemplate,
) {
	/** The page of [owner]'s run [run] that [query] asks for, with the names in [columns] for the stored positions. */
	fun page(
		owner: OwnerId,
		run: RunId,
		columns: List<String>,
		query: RuleQuery,
	): RulePage {
		val parameters =
			MapSqlParameterSource()
				.addValue("owner", owner.value)
				.addValue("run", run.value)
				.addValue("column", query.column)
				.addValue("text", query.text)
				.addValue("value", query.after?.value)
				.addValue("id", query.after?.id)
				.addValue("more", PAGE + 1)
		val (column, after, order) = if (query.sort == RuleSort.COVERAGE) BY_COVERAGE else BY_LENGTH
		val conditions =
			listOfNotNull(
				"owner_id = :owner and run_id = :run",
				"decision_attr = :column".takeIf { query.column != null },
				CONTAINS_TEXT.takeIf { query.text != null },
				after.takeIf { query.after != null },
			)
		val found =
			jdbc.query(
				"select $COLUMNS from rules where ${conditions.joinToString(" and ")} order by $order limit :more",
				parameters,
			) { row, _ ->
				row.rule(columns) to
					Position(row.getLong(column), row.getLong("id"))
			}
		return RulePage(found.take(PAGE).map { it.first }, if (found.size > PAGE) found[PAGE - 1].second else null)
	}

	private companion object {
		const val PAGE = 50
		const val COLUMNS = "decision_attr, condition_attrs, condition_values, decision, support, length, id"

		/** The column to sort by, what comes after a position, and the order. */
		val BY_COVERAGE = Triple("support", "(support, id) < (:value, :id)", "support desc, id desc")
		val BY_LENGTH = Triple("length", "(length, id) > (:value, :id)", "length, id")

		/** All values in one text, so that a rule is looked at once; they are separated by what nobody can type. */
		const val CONTAINS_TEXT =
			"strpos(lower((decision || chr(1) || array_to_string(condition_values, chr(1))) collate pg_c_utf8), " +
				"lower(:text collate pg_c_utf8)) > 0"
	}
}
