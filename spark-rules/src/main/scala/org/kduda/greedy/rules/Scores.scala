package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.functions.col
import org.apache.spark.sql.functions.lit
import org.apache.spark.sql.functions.log2
import org.apache.spark.sql.functions.pow
import org.apache.spark.sql.functions.rint
import org.apache.spark.sql.functions.when
import org.apache.spark.sql.types.DecimalType
import org.apache.spark.sql.types.DoubleType

/** The score of a candidate condition as a sort key: smaller is better; ties fall to the attribute index outside this
  * object. Keys read the long columns `nT` = N(T), `nTd` = N(T,d), `nTa` = N(T(a)) and `nTad` = N(T(a),d) of a rule's
  * subtable T, its decision d and the candidate condition a.
  *
  * Scores are compared exactly (registry #12), with one documented limit:
  *   - M and maxCov are counts.
  *   - RM `m / nTa` and poly `beta / (alpha + 1)` are decimal quotients of `decimal(20,0)` counts, which Spark types
  *     with at least 18 fraction digits under either `spark.sql.decimalOperations.allowPrecisionLoss`. Distinct
  *     fractions with denominators below 10^9 differ by more than 10^-18, so below 10^9 rows the order is exact.
  *   - log `beta / log2(alpha + 2)`: with `alpha + 2 = c^k`, `c` not a perfect power, the key is
  *     `-((beta / k) / log2(c))` in double (0 when `beta` is 0). Equal scores have the same `c` and equal `beta / k`,
  *     so their keys are bitwise equal (both divisions are correctly rounded); the decomposition is exact below 2^53.
  *     Unequal scores closer than double precision (roughly 10^7 rows behind one rule) are ordered as double arithmetic
  *     orders them, which may differ from the exact order. The exact order would need a UDF.
  */
private[rules] object Scores {

  val NT = "nT"
  val NTd = "nTd"
  val NTa = "nTa"
  val NTad = "nTad"

  /** Wide enough for any long count, with no fraction digits. */
  private val Count = DecimalType(20, 0)

  /** Largest k tried in `alpha + 2 = c^k`: 2^63 bounds the counts. */
  private val MaxExponent = 62

  /** The primes up to MaxExponent: a value is a perfect power exactly when it is a perfect p-th power of one. */
  private val PrimeExponents = (2 to MaxExponent).filter(k => (2 until k).forall(k % _ != 0))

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
    case Heuristic.RM      => m.cast(Count) / col(NTa).cast(Count)
    case Heuristic.MAX_COV => alpha
    case Heuristic.POLY    => -(beta.cast(Count) / (alpha + lit(1)).cast(Count))
    case Heuristic.LOG     => logKey
  }

  private def logKey: Column = {
    val x = (alpha + lit(2)).cast(DoubleType)
    def root(k: Int): Column = rint(pow(x, lit(1.0 / k)))
    // c >= 2, so c^k >= 2^k: the guard skips the exponents too large for x, and && skips their powers
    def isPower(k: Int): Column = x >= lit(math.pow(2, k)) && pow(root(k), lit(k.toDouble)) === x
    def score(c: Column, k: Int): Column = -((beta.cast(DoubleType) / lit(k.toDouble)) / log2(c))
    // the largest k first, so c is not a perfect power; each branch computes its own key, because a struct of c and k
    // would run the whole chain once per field
    val exponents = MaxExponent to 2 by -1
    val decomposed = exponents.tail
      .foldLeft(when(isPower(exponents.head), score(root(exponents.head), exponents.head))) { (chain, k) =>
        chain.when(isPower(k), score(root(k), k))
      }
      .otherwise(score(x, 1))
    // most values are no perfect power, which the prime exponents alone decide
    val perfect = PrimeExponents.map(isPower).reduce(_ || _)
    when(beta === 0, lit(0.0)).when(!perfect, score(x, 1)).otherwise(decomposed)
  }
}
