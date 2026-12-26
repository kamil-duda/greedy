package org.kduda.greedy.app.export

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.PreparedStatementCreator
import org.springframework.jdbc.core.ResultSetExtractor
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet

/** The rules Spark stored, of an owner's run. */
@Repository
@CoveredByIntegrationTests
class RuleRepository(
	private val jdbc: JdbcTemplate,
) {
	/**
	 * Gives the rules of [owner]'s run [run] to [read], one at a time from a cursor, with the names in [columns] for the
	 * stored positions: ordered by decision attribute, then decision, then conditions, attributes as in the dataset and
	 * text by code point. The sequence ends with the call, and holds a connection until then.
	 */
	@Transactional(readOnly = true) // PostgreSQL reads through a cursor only inside a transaction
	fun stream(
		owner: OwnerId,
		run: RunId,
		columns: List<String>,
		read: (Sequence<Rule>) -> Unit,
	) = cursor("$RULES order by decision_attr, $ORDER", listOf(owner.value, run.value), { it.rule(columns) }, read)

	/**
	 * Gives [read] the rules of [owner]'s run [run] as a set for each column that has any, in the order of the columns,
	 * all as they are at one moment. Names, order and sequences are as in [stream].
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ) // a deletion between two queries is not seen
	fun ruleSets(
		owner: OwnerId,
		run: RunId,
		columns: List<String>,
		read: (RuleSet) -> Unit,
	) = jdbc
		.query(
			"select decision_attr, count(*) as rules, count(distinct decision) as decisions from rules " +
				"where owner_id = ? and run_id = ? group by decision_attr order by decision_attr",
			{ row, _ ->
				StoredRuleSet(
					listOf(owner.value, run.value, row.getLong("decision_attr")),
					columns,
					decisionCount = row.getLong("decisions"),
					ruleCount = row.getLong("rules"),
				)
			},
			owner.value,
			run.value,
		).forEach(read)

	/** @param place the owner, the run and the decided column */
	private inner class StoredRuleSet(
		private val place: List<Long>,
		private val columns: List<String>,
		override val decisionCount: Long,
		override val ruleCount: Long,
	) : RuleSet {
		override val column = place.last().toInt()

		override fun decisions(read: (Sequence<String>) -> Unit) =
			cursor(
				"select distinct decision from rules where owner_id = ? and run_id = ? and decision_attr = ? order by decision",
				place,
				{ it.getString("decision") },
				read,
			)

		override fun rules(read: (Sequence<Rule>) -> Unit) =
			cursor("$RULES and decision_attr = ? order by $ORDER", place, { it.rule(columns) }, read)
	}

	/** Gives [read] the rows of [sql] one at a time. */
	private fun <T : Any> cursor(
		sql: String,
		args: List<Long>,
		one: (ResultSet) -> T,
		read: (Sequence<T>) -> Unit,
	) {
		val statement =
			PreparedStatementCreator { connection ->
				connection.prepareStatement(sql).apply {
					fetchSize = FETCH_SIZE
					args.forEachIndexed { index, value -> setLong(index + 1, value) }
				}
			}
		jdbc.query(
			statement,
			ResultSetExtractor { row -> read(generateSequence { if (row.next()) one(row) else null }) },
		)
	}

	private companion object {
		const val RULES =
			"select decision_attr, condition_attrs, condition_values, decision, support from rules " +
				"where owner_id = ? and run_id = ?"
		const val ORDER = "decision, condition_attrs, condition_values"
		const val FETCH_SIZE = 10_000
	}
}

/** The rule in this row of `rules`, with the names in [columns] for the stored positions. */
internal fun ResultSet.rule(columns: List<String>): Rule {
	val attributes = getArray("condition_attrs").array as Array<*>
	val values = getArray("condition_values").array as Array<*>
	return Rule(
		columns[getInt("decision_attr")],
		attributes.zip(values) { attribute, value -> Condition(columns[attribute as Int], value as String) },
		getString("decision"),
		getLong("support"),
	)
}
