package org.kduda.greedy.rules

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.types.DoubleType
import org.apache.spark.sql.types.LongType
import org.apache.spark.sql.types.StringType
import org.kduda.greedy.rules.testing.TestSpark
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters._

class RuleStatisticsSpec extends AnyFunSuite with Matchers {

  /** A rules DataFrame of [[RuleColumns.schema]]: (decision attribute, number of conditions, support). */
  private def rules(rows: (String, Int, Long)*): DataFrame = {
    val data = rows.map { case (attribute, length, support) =>
      Row(attribute, (1 to length).map(i => Row(s"A$i", "0")), "y", support)
    }
    TestSpark.session.createDataFrame(data.asJava, RuleColumns.schema)
  }

  test("one row per decision attribute with the count, coverage and length statistics of its rules") {
    val summary = RuleStatistics
      .summarize(rules(("D", 2, 1L), ("D", 1, 4L), ("D", 3, 2L), ("E", 1, 5L)))
      .collect()
      .map(row => row.getString(0) -> row.toSeq.tail)
      .toMap

    summary shouldBe Map(
      "D" -> Seq[Any](3L, 1L, 4L, 7L, 7.0 / 3, 1L, 3L, 6L, 2.0),
      "E" -> Seq[Any](1L, 5L, 5L, 5L, 5.0, 1L, 1L, 1L, 1.0)
    )
  }

  test("the columns are named in StatisticsColumns, with their types") {
    RuleStatistics.summarize(rules(("D", 1, 1L))).schema.map(f => f.name -> f.dataType) shouldBe Seq(
      StatisticsColumns.DecisionAttribute -> StringType,
      StatisticsColumns.Rules -> LongType,
      StatisticsColumns.CoverageMin -> LongType,
      StatisticsColumns.CoverageMax -> LongType,
      StatisticsColumns.CoverageSum -> LongType,
      StatisticsColumns.CoverageAvg -> DoubleType,
      StatisticsColumns.LengthMin -> LongType,
      StatisticsColumns.LengthMax -> LongType,
      StatisticsColumns.LengthSum -> LongType,
      StatisticsColumns.LengthAvg -> DoubleType
    )
    Seq(
      StatisticsColumns.DecisionAttribute,
      StatisticsColumns.Rules,
      StatisticsColumns.CoverageMin,
      StatisticsColumns.CoverageMax,
      StatisticsColumns.CoverageSum,
      StatisticsColumns.CoverageAvg,
      StatisticsColumns.LengthMin,
      StatisticsColumns.LengthMax,
      StatisticsColumns.LengthSum,
      StatisticsColumns.LengthAvg
    ) shouldBe Seq(
      "decision_attribute",
      "rules",
      "coverage_min",
      "coverage_max",
      "coverage_sum",
      "coverage_avg",
      "length_min",
      "length_max",
      "length_sum",
      "length_avg"
    )
  }

  test("no rules give no rows") {
    RuleStatistics.summarize(rules()).count() shouldBe 0
  }

  test("statistics of induced rules") {
    val induced = RuleInduction.induce(
      testing.Tables.table("A,B,D", "0,0,y", "0,1,y", "1,0,n", "1,1,n"),
      Mode.DECISION_TABLE,
      Heuristic.M
    )
    RuleStatistics.summarize(induced).collect().map(_.toSeq).toSeq shouldBe
      Seq(Seq[Any]("D", 2L, 2L, 2L, 4L, 2.0, 1L, 1L, 2L, 1.0))
  }
}
