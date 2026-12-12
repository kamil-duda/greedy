package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.functions._
import org.apache.spark.sql.types.LongType

/** The columns of [[RuleStatistics.summarize]]: per decision attribute, the number of rules and the minimum, maximum,
  * sum and average of their coverage (support) and length (number of conditions). Counts, minima, maxima and sums are
  * `long`, averages `double`.
  */
object StatisticsColumns {
  val DecisionAttribute = "decision_attribute"
  val Rules = "rules"
  val CoverageMin = "coverage_min"
  val CoverageMax = "coverage_max"
  val CoverageSum = "coverage_sum"
  val CoverageAvg = "coverage_avg"
  val LengthMin = "length_min"
  val LengthMax = "length_max"
  val LengthSum = "length_sum"
  val LengthAvg = "length_avg"
}

/** Statistics of a run's rules, the numbers legacy's csv-with-metadata format printed. */
object RuleStatistics {

  /** One aggregation over `rules` (in [[RuleColumns]]): one row per decision attribute that has rules, in
    * [[StatisticsColumns]]. The sums and counts let a caller combine attributes, as legacy's single file did.
    */
  def summarize(rules: DataFrame): DataFrame = {
    val coverage = col(RuleColumns.Support)
    val length = size(col(RuleColumns.Conditions)).cast(LongType)
    rules
      .groupBy(col(RuleColumns.DecisionAttribute).as(StatisticsColumns.DecisionAttribute))
      .agg(
        count(lit(1)).as(StatisticsColumns.Rules),
        statistics(
          coverage,
          StatisticsColumns.CoverageMin,
          StatisticsColumns.CoverageMax,
          StatisticsColumns.CoverageSum
        ) ++
          statistics(length, StatisticsColumns.LengthMin, StatisticsColumns.LengthMax, StatisticsColumns.LengthSum): _*
      )
      .select(
        col(StatisticsColumns.DecisionAttribute),
        col(StatisticsColumns.Rules),
        col(StatisticsColumns.CoverageMin),
        col(StatisticsColumns.CoverageMax),
        col(StatisticsColumns.CoverageSum),
        (col(StatisticsColumns.CoverageSum) / col(StatisticsColumns.Rules)).as(StatisticsColumns.CoverageAvg),
        col(StatisticsColumns.LengthMin),
        col(StatisticsColumns.LengthMax),
        col(StatisticsColumns.LengthSum),
        (col(StatisticsColumns.LengthSum) / col(StatisticsColumns.Rules)).as(StatisticsColumns.LengthAvg)
      )
  }

  private def statistics(value: Column, minimum: String, maximum: String, total: String): Seq[Column] =
    Seq(min(value).as(minimum), max(value).as(maximum), sum(value).as(total))
}
