package org.kduda.greedy.rules

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.SparkSession
import org.apache.spark.sql.functions._

/** Reads uploaded datasets from the app's table `dataset_rows`: `row_no`, from 1 without gaps, and `vals`, the row's
  * values in upload order.
  */
object JdbcDatasets {

  /** A dataset as [[RuleInduction.induce]] takes it: one string column per name, in upload order.
    *
    * @param partitions
    *   parallel connections, each reading one range of row numbers
    */
  def read(
      spark: SparkSession,
      source: JdbcSource,
      datasetId: Long,
      columns: Array[String],
      rowCount: Long,
      partitions: Int
  ): DataFrame =
    // $COVERAGE-OFF$ needs a database; the app's integration tests read and write through both objects
    named(spark.read.format("jdbc").options(options(source, datasetId, rowCount, partitions)).load(), columns)
  // $COVERAGE-ON$

  /** Element `i` of `vals` as a column with the `i`-th name, verbatim. */
  def named(rows: DataFrame, columns: Array[String]): DataFrame =
    rows.select(columns.toSeq.zipWithIndex.map { case (name, i) => col("vals").getItem(i).as(name) }: _*)

  /** The options of the JDBC read. */
  def options(source: JdbcSource, datasetId: Long, rowCount: Long, partitions: Int): Map[String, String] =
    source.connection ++ Map(
      "dbtable" -> s"(select row_no, vals from dataset_rows where dataset_id = $datasetId) as t",
      "partitionColumn" -> "row_no",
      "lowerBound" -> "1",
      "upperBound" -> (rowCount + 1).toString,
      "numPartitions" -> partitions.toString,
      "fetchsize" -> source.fetchSize.toString
    )
}
