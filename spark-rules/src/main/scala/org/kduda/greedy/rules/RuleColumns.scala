package org.kduda.greedy.rules

import org.apache.spark.sql.types.ArrayType
import org.apache.spark.sql.types.LongType
import org.apache.spark.sql.types.StringType
import org.apache.spark.sql.types.StructField
import org.apache.spark.sql.types.StructType

/** The output contract of [[RuleInduction.induce]]: exactly this schema, one row per distinct rule, every column and
  * field non-null; an empty DataFrame of this schema when there are no rules.
  *
  *   - `decision_attribute string`: the attribute the rule decides (in mode `is`, each column in turn)
  *   - `conditions array<struct<attribute string, value string>>`: the conditions in the order they were chosen; no two
  *     rules of one decision attribute share a condition set, by construction (registry #1)
  *   - `decision string`: the decision value
  *   - `support long`: the number of distinct rows matching every condition and the decision
  *
  * An empty cell is the value `""`, never null.
  */
object RuleColumns {
  val DecisionAttribute = "decision_attribute"
  val Conditions = "conditions"
  val Attribute = "attribute"
  val Value = "value"
  val Decision = "decision"
  val Support = "support"

  val schema: StructType = StructType(
    Seq(
      StructField(DecisionAttribute, StringType, nullable = false),
      StructField(
        Conditions,
        ArrayType(
          StructType(
            Seq(StructField(Attribute, StringType, nullable = false), StructField(Value, StringType, nullable = false))
          ),
          containsNull = false
        ),
        nullable = false
      ),
      StructField(Decision, StringType, nullable = false),
      StructField(Support, LongType, nullable = false)
    )
  )
}
