package org.kduda.greedy.rules.oracle

import org.kduda.greedy.rules.Heuristic

/** The five scores and how they compare, under legacy or exact arithmetic.
  *
  *   - M: minimize `m`.
  *   - RM: minimize `m / nTa`.
  *   - maxCov: only conditions with `beta > 0`; minimize `alpha`.
  *   - poly: maximize `beta / (alpha + 1)`.
  *   - log: maximize `beta / log2(alpha + 2)`.
  */
object OracleScores {

  /** Whether condition counts `c` may be chosen at all: maxCov drops conditions that remove no other-decision row. */
  def eligible(heuristic: Heuristic, c: Counts): Boolean = heuristic != Heuristic.MAX_COV || c.beta > 0

  /** Negative when `x` scores strictly better than `y`, 0 when they tie under `arithmetic`, positive otherwise. */
  def compare(heuristic: Heuristic, arithmetic: Arithmetic)(x: Counts, y: Counts): Int =
    Integer.signum((heuristic, arithmetic) match {
      case (Heuristic.M, _)                       => java.lang.Long.compare(x.m, y.m)
      case (Heuristic.RM, Arithmetic.Legacy)      => java.lang.Float.compare(legacyRm(x), legacyRm(y))
      case (Heuristic.RM, Arithmetic.Exact)       => (BigInt(x.m) * y.nTa).compare(BigInt(y.m) * x.nTa)
      case (Heuristic.MAX_COV, Arithmetic.Legacy) => java.lang.Float.compare(legacyAlpha(x), legacyAlpha(y))
      case (Heuristic.MAX_COV, Arithmetic.Exact)  => java.lang.Long.compare(x.alpha, y.alpha)
      case (Heuristic.POLY, Arithmetic.Legacy)    => java.lang.Float.compare(legacyPoly(y), legacyPoly(x))
      case (Heuristic.POLY, Arithmetic.Exact)     =>
        (BigInt(y.beta) * (x.alpha + 1)).compare(BigInt(x.beta) * (y.alpha + 1))
      case (Heuristic.LOG, Arithmetic.Legacy) => java.lang.Double.compare(legacyLog(y), legacyLog(x))
      case (Heuristic.LOG, Arithmetic.Exact)  => exactLog(x, y)
    })

  // Legacy computed every count as a Float and subtracted in Float, exactly as written here

  private def legacyRm(c: Counts): Float = (c.nTa.toFloat - c.nTad.toFloat) / c.nTa.toFloat

  private def legacyAlpha(c: Counts): Float = c.nTd.toFloat - c.nTad.toFloat

  private def legacyBeta(c: Counts): Float = (c.nT.toFloat - c.nTd.toFloat) - (c.nTa.toFloat - c.nTad.toFloat)

  private def legacyPoly(c: Counts): Float = legacyBeta(c) / (legacyAlpha(c) + 1.0f)

  private def legacyLog(c: Counts): Double =
    legacyBeta(c) / (StrictMath.log10(legacyAlpha(c) + 2.0d) / StrictMath.log10(2.0))

  /** `x` beats `y` when `βx / log2(αx+2) > βy / log2(αy+2)`, that is when `(αy+2)^βx > (αx+2)^βy`. Doubles decide when
    * they differ clearly; otherwise the powers are compared exactly.
    */
  private def exactLog(x: Counts, y: Counts): Int = {
    val xBase = x.alpha + 2
    val yBase = y.alpha + 2
    val left = x.beta * math.log(yBase.toDouble)
    val right = y.beta * math.log(xBase.toDouble)
    if (math.abs(left - right) > 1e-9 * math.max(math.abs(left), math.abs(right))) java.lang.Double.compare(right, left)
    else BigInt(xBase).pow(y.beta.toInt).compare(BigInt(yBase).pow(x.beta.toInt))
  }
}
