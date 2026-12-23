package org.kduda.greedy.app.export

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.PreparedStatementCreator
import org.springframework.jdbc.core.ResultSetExtractor
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet

/** The rules Spark stored, of an owner's run. */
@Repository
@CoveredByIntegrationTests
class RuleRepository(
	private val jdbc: JdbcTemplate,
) {
	/** Whether [owner]'s run [run] has any rules. */
	fun exist(
		owner: OwnerId,
		run: RunId,
	): Boolean =
		jdbc.queryForObject(
			"select exists (select from rules where owner_id = ? and run_id = ?)",
			Boolean::class.java,
			owner.value,
			run.value,
		) == true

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
	) {
		val statement =
			PreparedStatementCreator { connection ->
				connection.prepareStatement(SELECT).apply {
					fetchSize = FETCH_SIZE
					setLong(1, owner.value)
					setLong(2, run.value)
				}
			}
		jdbc.query(
			statement,
			ResultSetExtractor { row -> read(generateSequence { if (row.next()) row.rule(columns) else null }) },
		)
	}

	private companion object {
		const val SELECT =
			"select decision_attr, condition_attrs, condition_values, decision, support from rules " +
				"where owner_id = ? and run_id = ? order by decision_attr, decision, condition_attrs, condition_values"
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
