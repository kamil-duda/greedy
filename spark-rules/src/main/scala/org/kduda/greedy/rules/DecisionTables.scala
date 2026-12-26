package org.kduda.greedy.rules

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.functions._
import org.apache.spark.sql.types.IntegerType
import org.apache.spark.sql.types.LongType
import org.apache.spark.sql.types.StringType
import org.apache.spark.sql.types.StructField
import org.apache.spark.sql.types.StructType

/** Turns the uploaded table into the decision tables the rules are induced from, in long form: rows de-duplicated,
  * those without a decision left out, then each inconsistent group (distinct rows with equal conditions) replaced by
  * one row with the group's most common decision, counted over the table's distinct rows.
  *
  * Columns are renamed by position and never parsed. A null cell and every way to write a missing value
  * ([[MissingValues]]) are `""`, one value like any other in a condition (registry #9). A group with such a condition
  * is resolved like any other (legacy's join never matched it and left the table inconsistent, registry #10). Of
  * decisions with the same count the smallest value wins (registry #2).
  */
private[rules] object DecisionTables {

  /** A decision table: its decision column and its condition columns, as (original position, name) in input order. */
  final case class TableSpec(index: Int, decisionAttribute: String, conditionAttributes: Vector[(Int, String)])

  /** The prepared decision tables.
    *
    * @param rows
    *   `table int, row long, decision string`: one per prepared row; `table` is the decision column's position
    * @param cells
    *   `table int, row long, attr int, value string`: one per prepared row and condition column; `attr` is the column's
    *   original position
    * @param tables
    *   every decision table of the mode, from the schema alone; tables with fewer than two decisions have no rows
    */
  final case class Prepared(rows: DataFrame, cells: DataFrame, tables: Vector[TableSpec])

  val Table = "table"
  val RowId = "row"
  val Decision = "decision"
  val Attr = "attr"
  val Value = "value"

  private val Values = "vals"
  private val Conditions = "conditions"
  private val DecisionCount = "decision_count"
  private val GroupSize = "group_size"

  private val rowsSchema = StructType(
    Seq(StructField(Table, IntegerType), StructField(RowId, LongType), StructField(Decision, StringType))
  )

  private val cellsSchema = StructType(
    Seq(
      StructField(Table, IntegerType),
      StructField(RowId, LongType),
      StructField(Attr, IntegerType),
      StructField(Value, StringType)
    )
  )

  def prepare(data: DataFrame, mode: Mode): Prepared = {
    val names = data.columns.toVector
    val tables = specs(names, mode)
    if (tables.isEmpty) {
      val spark = data.sparkSession
      val none = java.util.Collections.emptyList[Row]()
      Prepared(spark.createDataFrame(none, rowsSchema), spark.createDataFrame(none, cellsSchema), tables)
    } else {
      val numbered = resolveInconsistencies(decisionTables(data, names.size, tables))
        .withColumn(RowId, monotonically_increasing_id())
        .localCheckpoint()
      val rows = numbered.select(Table, RowId, Decision)
      val position = col("pos")
      val cells = numbered
        .select(col(Table), col(RowId), posexplode(col(Conditions)))
        .select(
          col(Table),
          col(RowId),
          when(position < col(Table), position).otherwise(position + 1).as(Attr),
          col("col").as(Value)
        )
        .localCheckpoint()
      Prepared(rows, cells, tables)
    }
  }

  /** Mode `dt`: the last column is the decision. Mode `is`: every column in turn, the others as conditions. */
  private def specs(names: Vector[String], mode: Mode): Vector[TableSpec] = {
    val decisions =
      if (names.isEmpty) Vector.empty
      else if (mode == Mode.DECISION_TABLE) Vector(names.size - 1)
      else names.indices.toVector
    decisions.map { decision =>
      TableSpec(decision, names(decision), names.indices.filter(_ != decision).map(i => i -> names(i)).toVector)
    }
  }

  /** `table, conditions array<string>, decision`: the distinct rows of every decision table that have a decision. */
  private def decisionTables(data: DataFrame, width: Int, tables: Vector[TableSpec]): DataFrame = {
    val positional = (0 until width).map(i => s"c$i")
    data
      .toDF(positional: _*)
      .select(array(positional.map(name => MissingValues.normalized(col(name))): _*).as(Values))
      .distinct()
      .select(explode(array(tables.map(t => lit(t.index)): _*)).as(Table), col(Values))
      .select(
        col(Table),
        filter(col(Values), (_, position) => position =!= col(Table)).as(Conditions),
        col(Values).getItem(col(Table)).as(Decision)
      )
      .where(col(Decision) =!= lit(""))
  }

  /** Replaces each inconsistent group (distinct rows with equal conditions) by one row with its most common decision,
    * on a tie the smallest in Spark's binary string order (UTF-8 bytes, i.e. code points; registry #2), then drops the
    * tables left with fewer than two decisions (a join, not a driver read).
    */
  private def resolveInconsistencies(expanded: DataFrame): DataFrame = {
    val counts = expanded.groupBy(Table, Decision).agg(count(lit(1)).as(DecisionCount))
    val sized =
      expanded.join(expanded.groupBy(Table, Conditions).agg(count(lit(1)).as(GroupSize)), Seq(Table, Conditions))
    val inconsistent = col(GroupSize) > 1
    val untouched = sized.where(!inconsistent).select(Table, Conditions, Decision)
    val merged = sized
      .where(inconsistent)
      .join(counts, Seq(Table, Decision))
      .groupBy(Table, Conditions)
      .agg(min(struct((-col(DecisionCount)).as(DecisionCount), col(Decision))).getField(Decision).as(Decision))
    val resolved = untouched.unionByName(merged)
    val decided = resolved.groupBy(Table).agg(count_distinct(col(Decision)).as("decisions")).where(col("decisions") > 1)
    resolved.join(decided.select(Table), Seq(Table))
  }
}
