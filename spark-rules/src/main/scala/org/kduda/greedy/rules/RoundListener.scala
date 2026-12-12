package org.kduda.greedy.rules

/** Hears the progress of [[RuleInduction.induce]]: called after every round, in which each unfinished rule gains one
  * condition. A run without rules (no decision table with two decisions) has no rounds, so it is never called. The
  * trait compiles to a JVM interface, so Java and Kotlin pass a lambda.
  */
trait RoundListener {

  /** @param round
    *   the round just finished, from 1
    * @param unfinishedRules
    *   rules still growing; 0 after the last round
    */
  def roundFinished(round: Int, unfinishedRules: Long): Unit
}

object RoundListener {

  /** Ignores every round. */
  val Silent: RoundListener = (_, _) => ()
}
