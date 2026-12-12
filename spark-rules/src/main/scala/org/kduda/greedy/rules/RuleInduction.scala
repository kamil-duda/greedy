package org.kduda.greedy.rules

import org.apache.spark.sql.DataFrame

/** Induces decision rules from a table with a greedy heuristic, as Spark transformations. */
object RuleInduction {

  /** [[induce(data:org\.apache\.spark\.sql\.DataFrame,mode:org\.kduda\.greedy\.rules\.Mode,heuristic:org\.kduda\.greedy\.rules\.Heuristic,listener:org\.kduda\.greedy\.rules\.RoundListener)* induce]]
    * without progress reports.
    */
  def induce(data: DataFrame, mode: Mode, heuristic: Heuristic): DataFrame =
    induce(data, mode, heuristic, RoundListener.Silent)

  /** Runs every round before it returns, so the Spark jobs of the induction run inside this call. The DataFrame it
    * returns reads local checkpoints of `data`'s session: read it before that session closes.
    *
    * @param data
    *   one string column per attribute, in upload order, named as uploaded; a null cell counts as an empty one
    * @param mode
    *   how `data` is read: one decision table, or an information system with one decision table per column
    * @param heuristic
    *   the score that picks each rule's next condition
    * @param listener
    *   called after every round
    * @return
    *   the rules, in [[RuleColumns]]; an empty DataFrame of that schema when there are none
    * @throws IllegalStateException
    *   when rows with equal conditions and different decisions remain after preparation; preparation resolves every
    *   such group (registry #10), so this signals a broken invariant, not a property of the input
    */
  def induce(data: DataFrame, mode: Mode, heuristic: Heuristic, listener: RoundListener): DataFrame =
    Rounds.run(DecisionTables.prepare(data, mode), heuristic, listener)
}
