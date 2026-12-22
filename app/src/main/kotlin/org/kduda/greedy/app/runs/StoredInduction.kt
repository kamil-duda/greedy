package org.kduda.greedy.app.runs

import org.apache.spark.sql.Row
import org.apache.spark.sql.SparkSession
import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.rules.JdbcDatasets
import org.kduda.greedy.rules.JdbcRules
import org.kduda.greedy.rules.JdbcSource
import org.kduda.greedy.rules.RuleInduction
import org.kduda.greedy.rules.RuleStatistics
import org.kduda.greedy.rules.StatisticsColumns
import org.springframework.stereotype.Component

/** The engine on a stored dataset: Spark's executors read its rows and write the rules, none of which pass the app. */
@Component
@CoveredByIntegrationTests
class StoredInduction(
	properties: GreedyProperties,
) {
	private val spark = properties.spark
	private val source = JdbcSource(spark.jdbcUrl, spark.jdbcUser, spark.jdbcPassword, spark.fetchSize)

	/** Stores the rules of [run] on [dataset], which is READY, and returns their statistics. */
	fun induce(
		session: SparkSession,
		run: Run,
		dataset: Dataset,
	): List<RunStatistics> {
		val columns = checkNotNull(dataset.columns).toTypedArray()
		val rowCount = checkNotNull(dataset.rowCount)
		val partitions = spark.readPartitions(dataset.sizeBytes)
		val data = JdbcDatasets.read(session, source, dataset.id.value, columns, rowCount, partitions)
		val rules = RuleInduction.induce(data, run.mode, run.heuristic)
		JdbcRules.append(
			rules,
			source,
			columns,
			run.id.value,
			run.owner.value,
			spark.writePartitions,
			spark.writeBatchSize,
		)
		return RuleStatistics.summarize(rules).collectAsList().map { statistics(it, columns) }
	}

	private fun statistics(
		row: Row,
		columns: Array<String>,
	) = RunStatistics(
		columns.indexOf(row.getAs<String>(StatisticsColumns.DecisionAttribute())),
		row.getAs(StatisticsColumns.Rules()),
		row.getAs(StatisticsColumns.CoverageMin()),
		row.getAs(StatisticsColumns.CoverageMax()),
		row.getAs(StatisticsColumns.CoverageSum()),
		row.getAs(StatisticsColumns.LengthMin()),
		row.getAs(StatisticsColumns.LengthMax()),
		row.getAs(StatisticsColumns.LengthSum()),
	)
}
