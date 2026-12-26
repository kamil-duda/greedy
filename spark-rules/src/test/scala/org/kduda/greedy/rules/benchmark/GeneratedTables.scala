package org.kduda.greedy.rules.benchmark

import org.apache.spark.sql.Column
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.SparkSession
import org.apache.spark.sql.functions._

/** Tables of any size for the benchmark, made by Spark itself, so that nothing has to be sent to it.
  *
  * Every value follows from its row, its column and the seed alone. Columns have from 2 to 50 values, some of which are
  * much more common than others. The last column has three, and follows from three other columns in 19 rows out of 20;
  * the rest are noise, for which rules get long.
  */
object GeneratedTables {

  /** How many values a column has, over and over. */
  private val Cardinalities = Vector(3, 5, 4, 10, 2, 8, 20, 50)
  private val Decisions = 3
  private val NoiseIn = 20

  def table(session: SparkSession, rows: Long, columns: Int, seed: Long): DataFrame = {
    require(columns > 3, s"$columns columns: the last one follows from three others")
    val conditions = (0 until columns - 1).map(value(_, seed))
    val pattern = conditions.take(3).zip(Seq(1, 2, 3)).map { case (value, weight) => value * weight }.reduce(_ + _)
    val decision =
      when(draw(columns, seed) % NoiseIn === 0, draw(columns + 1, seed) % Decisions).otherwise(pattern % Decisions)
    val named = conditions.zipWithIndex.map { case (value, index) => concat(lit("v"), value).as(s"c$index") }
    session.range(rows).select(named :+ concat(lit("d"), decision).as("d"): _*)
  }

  /** The smaller of two draws, so that small values are the common ones. */
  private def value(column: Int, seed: Long): Column = {
    val values = Cardinalities(column % Cardinalities.size)
    least(draw(2 * column + 100, seed) % values, draw(2 * column + 101, seed) % values)
  }

  /** A number from 0, which looks random, for the row and `place`. */
  private def draw(place: Int, seed: Long): Column = pmod(xxhash64(col("id"), lit(place), lit(seed)), lit(1L << 40))
}
