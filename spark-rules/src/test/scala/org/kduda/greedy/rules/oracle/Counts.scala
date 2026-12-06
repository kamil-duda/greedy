package org.kduda.greedy.rules.oracle

/** The counts behind every score, for a rule's current subtable T, the row's decision d and a candidate condition a:
  * N(T), N(T,d), N(T(a)) and N(T(a),d).
  */
final case class Counts(nT: Long, nTd: Long, nTa: Long, nTad: Long) {

  /** M(T(a)): rows of T(a) with another decision. */
  def m: Long = nTa - nTad

  /** Rows with another decision that condition a removes from T. */
  def beta: Long = (nT - nTd) - m

  /** Rows with decision d that condition a removes from T. */
  def alpha: Long = nTd - nTad
}
