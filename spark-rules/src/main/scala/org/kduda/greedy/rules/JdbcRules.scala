package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.SaveMode
import org.apache.spark.sql.functions._
import org.apache.spark.sql.types.IntegerType

/** Writes induced rules to the app's table `rules`, which names attributes by their position in the dataset, from 0. */
object JdbcRules {

  /** Appends `rules` (in [[RuleColumns]]) as rules of a run. Each partition is a transaction of its own, so a failed or
    * cancelled write leaves some of them behind, and a task retried after its commit writes its rules twice: the caller
    * compares the number of rows with the number of rules, and deletes them all when the run fails.
    *
    * @param columns
    *   the dataset's column names, in upload order
    * @param partitions
    *   at most this many parallel connections
    */
  def append(
      rules: DataFrame,
      source: JdbcSource,
      columns: Array[String],
      runId: Long,
      ownerId: Long,
      partitions: Int,
      batchSize: Int
  ): Unit =
    // $COVERAGE-OFF$ needs a database; the app's integration tests read and write through both objects
    stored(rules, columns, runId, ownerId)
      .coalesce(partitions)
      .write
      .format("jdbc")
      .options(options(source, batchSize))
      .mode(SaveMode.Append)
      .save()
  // $COVERAGE-ON$

  /** `rules` with the columns of the table. */
  def stored(rules: DataFrame, columns: Array[String], runId: Long, ownerId: Long): DataFrame = {
    val names = array(columns.toSeq.map(lit): _*)
    def position(name: Column) = (array_position(names, name) - 1).cast(IntegerType)
    val conditions = col(RuleColumns.Conditions)
    rules.select(
      lit(runId).as("run_id"),
      lit(ownerId).as("owner_id"),
      position(col(RuleColumns.DecisionAttribute)).as("decision_attr"),
      transform(conditions, condition => position(condition.getField(RuleColumns.Attribute))).as("condition_attrs"),
      transform(conditions, condition => condition.getField(RuleColumns.Value)).as("condition_values"),
      col(RuleColumns.Decision).as("decision"),
      col(RuleColumns.Support).as("support"),
      size(conditions).as("length")
    )
  }

  /** The options of the JDBC write. PostgreSQL's error details stay out of Spark's logs: they quote the rows. */
  def options(source: JdbcSource, batchSize: Int): Map[String, String] = {
    val separator = if (source.url.contains("?")) "&" else "?"
    source.connection ++ Map(
      "url" -> s"${source.url}${separator}reWriteBatchedInserts=true&logServerErrorDetail=false",
      "dbtable" -> "rules",
      "batchsize" -> batchSize.toString
    )
  }
}
