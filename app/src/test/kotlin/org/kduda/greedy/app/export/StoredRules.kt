package org.kduda.greedy.app.export

import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.testing.containers.TestStack
import java.sql.Connection

/** Writes SUCCEEDED runs with given rules, as the superuser and in the order given, in place of Spark. */
class StoredRules : AutoCloseable {
	private val connection: Connection = TestStack.superuser().apply { autoCommit = false }

	/** A run of [heuristic] in [mode] (their codes) on [dataset] that found [rules]. */
	fun run(
		dataset: Dataset,
		mode: String,
		heuristic: String,
		rules: List<Rule>,
	): RunId {
		val run =
			connection
				.prepareStatement(
					"insert into runs (owner_id, dataset_id, mode, heuristic, status) values (?, ?, ?, ?, 'SUCCEEDED') returning id",
				).use { insert ->
					insert.bind(dataset.owner.value, dataset.id.value, mode, heuristic)
					insert.executeQuery().use {
						it.next()
						it.getLong(1)
					}
				}
		val columns = checkNotNull(dataset.columns)
		connection.prepareStatement("insert into rules values (?, ?, ?, ?, ?, ?, ?, ?)").use { insert ->
			for (rule in rules) {
				insert.bind(
					run,
					dataset.owner.value,
					columns.indexOf(rule.decisionAttribute),
					connection.createArrayOf("int4", rule.conditions.map { columns.indexOf(it.attribute) }.toTypedArray()),
					connection.createArrayOf("text", rule.conditions.map { it.value }.toTypedArray()),
					rule.decision,
					rule.support,
					rule.conditions.size,
				)
				insert.addBatch()
			}
			insert.executeBatch()
		}
		connection.commit()
		return RunId(run)
	}

	override fun close() = connection.close()

	private fun java.sql.PreparedStatement.bind(vararg values: Any) =
		values.forEachIndexed { i, value -> setObject(i + 1, value) }
}
