package org.kduda.greedy.rules.testing

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.SparkSession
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

  /** A table from comma-separated fields, e.g. `table("A,B,D", "0,1,y", ",1,n")`: shorthand for
    * `dataFrame(InMemoryTable.literal(...))`.
    */
  def table(header: String, rows: String*): DataFrame = dataFrame(InMemoryTable.literal(header, rows: _*))

  /** A golden input file as read by `InputTables.read`. */
  def fromInput(input: InputTable): DataFrame = dataFrame(InMemoryTable.fromInput(input))

  /** The DataFrame of an in-memory table. */
  def dataFrame(table: InMemoryTable): DataFrame = dataFrame(TestSpark.session, table)

  /** The same in `session`. */
  def dataFrame(session: SparkSession, table: InMemoryTable): DataFrame = {
    val schema = StructType(table.columns.map(StructField(_, StringType, nullable = true)))
    session.createDataFrame(table.rows.map(Row.fromSeq).asJava, schema)
  }
}
