package org.kduda.greedy.rules.testing

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.RuleInduction
import org.kduda.greedy.rules.oracle.Oracle
import org.kduda.greedy.rules.oracle.Semantics

/** Something that induces rules from an in-memory table: the engine or the reference implementation. The shared
  * behaviours run on both.
  */
trait Inducer {
  def name: String

  def rules(table: InMemoryTable, mode: Mode, heuristic: Heuristic): Seq[RuleRow]

  /** The registry changes this inducer does not implement yet: their tests must fail on it, and count as pending. */
  def pendingRegistry: Set[Int]

  /** What it throws on a prepared table that is still inconsistent (legacy semantics before registry #10). */
  def inconsistentTableFailure: Class[_ <: Exception]
}

/** The reference implementation under `semantics`. */
final case class OracleInducer(semantics: Semantics) extends Inducer {
  override def name: String = s"oracle $semantics"

  override def rules(table: InMemoryTable, mode: Mode, heuristic: Heuristic): Seq[RuleRow] =
    Oracle.induce(table, mode, heuristic, semantics)

  override def pendingRegistry: Set[Int] = Set.empty

  override def inconsistentTableFailure: Class[_ <: Exception] = classOf[NoSuchElementException]
}

/** [[RuleInduction.induce]] on [[TestSpark.session]]. */
object EngineInducer extends Inducer {
  override def name: String = "engine"

  override def rules(table: InMemoryTable, mode: Mode, heuristic: Heuristic): Seq[RuleRow] =
    Rules.rows(RuleInduction.induce(Tables.dataFrame(table), mode, heuristic))

  override def pendingRegistry: Set[Int] = Set.empty

  override def inconsistentTableFailure: Class[_ <: Exception] = classOf[IllegalStateException]
}
