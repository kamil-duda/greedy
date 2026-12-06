package org.kduda.greedy.rules.testing

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.kduda.greedy.rules.RuleColumns
import org.kduda.greedy.testing.golden.LegacyCondition
import org.kduda.greedy.testing.golden.LegacyRule

import scala.jdk.CollectionConverters._

/** One rule, as the engine's [[RuleColumns]] and the reference implementation give it: conditions in the order chosen,
  * an empty value as `""`.
  */
final case class RuleRow(
    decisionAttribute: String,
    conditions: Vector[(String, String)],
    decision: String,
    support: Long
)

/** Reads a rules DataFrame of [[RuleColumns]] for assertions, in legacy terms: the compact notation of the legacy
  * characterization tests (`B=0 & A=0 => D=y [1]`) or the [[LegacyRule]]s of the golden `.rul` files. An empty value
  * (`""`) is printed as `null`, because legacy read an empty CSV cell as null and printed it so. Only the columns of
  * [[RuleColumns]] are read; other columns are ignored. The reference implementation's [[RuleRow]]s go through the same
  * notation.
  */
object Rules {

  /** Every rule of a rules DataFrame, in the order collected. */
  def rows(rules: DataFrame): Seq[RuleRow] =
    rules
      .select(RuleColumns.DecisionAttribute, RuleColumns.Conditions, RuleColumns.Decision, RuleColumns.Support)
      .collect()
      .toSeq
      .map { row =>
        val conditions = row.getSeq[Row](1).toVector.map { condition =>
          (condition.getAs[String](RuleColumns.Attribute), condition.getAs[String](RuleColumns.Value))
        }
        RuleRow(row.getString(0), conditions, row.getString(2), row.getLong(3))
      }

  /** Every rule in notation, conditions in stored order, all decision attributes together, sorted. */
  def render(rules: Seq[RuleRow]): Seq[String] =
    rules.map { rule =>
      val conditions = rule.conditions.map { case (attribute, value) => s"$attribute=${legacyValue(value)}" }
      s"${conditions.mkString(" & ")} => ${rule.decisionAttribute}=${legacyValue(rule.decision)} [${rule.support}]"
    }.sorted

  /** [[render]] of a rules DataFrame. */
  def render(rules: DataFrame): Seq[String] = render(rows(rules))

  /** Every rule as a [[LegacyRule]], conditions in stored order, in the given order. */
  def toLegacy(rules: Seq[RuleRow]): Seq[LegacyRule] =
    rules.map { rule =>
      val conditions = rule.conditions.map { case (attribute, value) =>
        new LegacyCondition(attribute, legacyValue(value))
      }
      new LegacyRule(conditions.asJava, rule.decisionAttribute, legacyValue(rule.decision), rule.support)
    }

  /** [[toLegacy]] of a rules DataFrame, in the order collected. */
  def toLegacy(rules: DataFrame): Seq[LegacyRule] = toLegacy(rows(rules))

  private def legacyValue(value: String): String = if (value.isEmpty) "null" else value
}
