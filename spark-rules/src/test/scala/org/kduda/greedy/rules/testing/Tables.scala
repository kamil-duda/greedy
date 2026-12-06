package org.kduda.greedy.rules.testing

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.types.StringType
import org.apache.spark.sql.types.StructField
import org.apache.spark.sql.types.StructType
import org.kduda.greedy.testing.golden.InputTable

import scala.jdk.CollectionConverters._

/** Input tables for [[org.kduda.greedy.rules.RuleInduction.induce]] on [[TestSpark.session]]: one string column per
  * attribute, in the given order, an empty cell as `""` (legacy read it as null). Columns are nullable, as Spark's
  * readers make them, but hold no null.
  */
object Tables {

  /** A table from comma-separated fields, e.g. `table("A,B,D", "0,1,y", ",1,n")`. An empty field is `""`; values
    * containing commas cannot be expressed here.
    */
  def table(header: String, rows: String*): DataFrame =
    create(header.split(",", -1).toSeq, rows.map(_.split(",", -1).toSeq))

  /** A golden input file as read by `InputTables.read`. */
  def fromInput(input: InputTable): DataFrame =
    create(input.getColumns.asScala.toSeq, input.getRows.asScala.toSeq.map(_.asScala.toSeq))

  private def create(columns: Seq[String], rows: Seq[Seq[String]]): DataFrame = {
    val schema = StructType(columns.map(StructField(_, StringType, nullable = true)))
    TestSpark.session.createDataFrame(rows.map(Row.fromSeq).asJava, schema)
  }
}
