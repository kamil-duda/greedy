package org.kduda.greedy.app.runs

import org.apache.spark.sql.Row
import org.apache.spark.sql.SparkSession
import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.rules.JdbcDatasets
import org.kduda.greedy.rules.JdbcRules
import org.kduda.greedy.rules.JdbcSource
import org.kduda.greedy.rules.RoundListener
import org.kduda.greedy.rules.RuleInduction
import org.kduda.greedy.rules.RuleStatistics
import org.kduda.greedy.rules.StatisticsColumns
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/** The engine on a stored dataset: Spark's executors read its rows and write the rules, none of which pass the app. */
@Component
@CoveredByIntegrationTests
class StoredInduction(
	properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val spark = properties.spark
	private val source = JdbcSource(spark.jdbcUrl, spark.jdbcUser, spark.jdbcPassword, spark.fetchSize)

	/**
	 * Stores the rules of [run] on [dataset], which is READY, and returns their statistics. [listener] hears of every
	 * round, and [check] is called before every step that follows; either may throw to end the run.
	 */
	fun induce(
		session: SparkSession,
		run: Run,
		dataset: Dataset,
		listener: RoundListener,
		check: () -> Unit,
	): List<RunStatistics> {
		val columns = checkNotNull(dataset.columns).toTypedArray()
		val rowCount = checkNotNull(dataset.rowCount)
		val partitions = spark.readPartitions(dataset.sizeBytes)
		val data = JdbcDatasets.read(session, source, dataset.id.value, columns, rowCount, partitions)
		val start = System.nanoTime()
		val rules = RuleInduction.induce(data, run.mode, run.heuristic, listener)
		val induced = System.nanoTime()
		check()
		JdbcRules.append(
			rules,
			source,
			columns,
			run.id.value,
			run.owner.value,
			spark.writePartitions,
			spark.writeBatchSize,
		)
		val written = System.nanoTime()
		check()
		val statistics = RuleStatistics.summarize(rules).collectAsList().map { statistics(it, columns) }
		log.info(
			"Run {}: {} rules; rows read and rules induced in {} ms, written in {} ms, summarized in {} ms",
			run.id.value,
			statistics.sumOf { it.rules },
			(induced - start) / NANOS_PER_MILLI,
			(written - induced) / NANOS_PER_MILLI,
			(System.nanoTime() - written) / NANOS_PER_MILLI,
		)
		return statistics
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

	private companion object {
		const val NANOS_PER_MILLI = 1_000_000L
	}
}
