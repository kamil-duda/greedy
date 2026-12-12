package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.functions.col
import org.apache.spark.sql.functions.lit
import org.apache.spark.sql.functions.log10
import org.apache.spark.sql.types.DoubleType
import org.apache.spark.sql.types.FloatType

/** The score of a candidate condition as a sort key: smaller is better; ties fall to the attribute index outside this
  * object. Keys read the long columns `nT` = N(T), `nTd` = N(T,d), `nTa` = N(T(a)) and `nTad` = N(T(a),d) of a rule's
  * subtable T, its decision d and the candidate condition a.
  *
  * The arithmetic is legacy's, rounding included: RM and poly in Float (Spark divides in double; rounding that quotient
  * to float gives the Float32 quotient, because 53 >= 2 * 24 + 2), the maxCov counts exact below 2^24, log in double
  * with `log10` (Spark's is `StrictMath.log10`).
  */
private[rules] object Scores {

  val NT = "nT"
  val NTd = "nTd"
  val NTa = "nTa"
  val NTad = "nTad"

  /** M(T(a)): rows of T(a) with another decision. */
  private def m: Column = col(NTa) - col(NTad)

  /** Rows with another decision that a removes from T. */
  private def beta: Column = col(NT) - col(NTd) - m

  /** Rows with decision d that a removes from T. */
  private def alpha: Column = col(NTd) - col(NTad)

  /** Whether the condition may be chosen: maxCov only takes conditions that remove a row with another decision. */
  def eligible(heuristic: Heuristic): Column =
    if (heuristic == Heuristic.MAX_COV) beta > 0 else lit(true)

  def key(heuristic: Heuristic): Column = heuristic match {
    case Heuristic.M       => m
    case Heuristic.RM      => (m.cast(FloatType) / col(NTa).cast(FloatType)).cast(FloatType)
    case Heuristic.MAX_COV => alpha
    case Heuristic.POLY    => -(beta.cast(FloatType) / (alpha.cast(FloatType) + lit(1.0f))).cast(FloatType)
    case Heuristic.LOG     => -(beta.cast(DoubleType) / (log10(alpha + lit(2.0)) / log10(lit(2.0))))
  }
}
