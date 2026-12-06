package org.kduda.greedy.rules.testing

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.kduda.greedy.rules.RuleColumns
import org.kduda.greedy.testing.golden.LegacyCondition
import org.kduda.greedy.testing.golden.LegacyRule

import scala.jdk.CollectionConverters._

/** Reads a rules DataFrame of [[RuleColumns]] for assertions, in legacy terms: the compact notation of the legacy
  * characterization tests (`B=0 & A=0 => D=y [1]`) or the [[LegacyRule]]s of the golden `.rul` files. An empty value
  * (`""`) is printed as `null`, because legacy read an empty CSV cell as null and printed it so. Only the columns of
  * [[RuleColumns]] are read; other columns are ignored.
  */
object Rules {

  private final case class Collected(
      decisionAttribute: String,
      conditions: Seq[(String, String)],
      decision: String,
      support: Long
  )

  /** Every rule in notation, conditions in stored order, all decision attributes together, sorted. */
  def render(rules: DataFrame): Seq[String] =
    collect(rules).map { rule =>
      val conditions = rule.conditions.map { case (attribute, value) => s"$attribute=${legacyValue(value)}" }
      s"${conditions.mkString(" & ")} => ${rule.decisionAttribute}=${legacyValue(rule.decision)} [${rule.support}]"
    }.sorted

  /** Every rule as a [[LegacyRule]], conditions in stored order, in the order collected. */
  def toLegacy(rules: DataFrame): Seq[LegacyRule] =
    collect(rules).map { rule =>
      val conditions = rule.conditions.map { case (attribute, value) =>
        new LegacyCondition(attribute, legacyValue(value))
      }
      new LegacyRule(conditions.asJava, rule.decisionAttribute, legacyValue(rule.decision), rule.support)
    }

  private def legacyValue(value: String): String = if (value.isEmpty) "null" else value

  private def collect(rules: DataFrame): Seq[Collected] =
    rules
      .select(RuleColumns.DecisionAttribute, RuleColumns.Conditions, RuleColumns.Decision, RuleColumns.Support)
      .collect()
      .toSeq
      .map { row =>
        val conditions = row.getSeq[Row](1).toSeq.map { condition =>
          (condition.getAs[String](RuleColumns.Attribute), condition.getAs[String](RuleColumns.Value))
        }
        Collected(row.getString(0), conditions, row.getString(2), row.getLong(3))
      }
}
