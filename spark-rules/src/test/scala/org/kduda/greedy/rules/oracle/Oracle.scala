package org.kduda.greedy.rules.oracle

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.RuleRow

import java.util.Locale
import scala.collection.mutable

/** One decision table after preparation: distinct rows, inconsistencies resolved as `Semantics` says. A row is its
  * condition values, in the order of `conditionAttributes`, and its decision.
  */
final case class PreparedTable(
    decisionAttribute: String,
    conditionAttributes: Vector[String],
    rows: Vector[(Vector[String], String)]
)

/** The reference implementation: a direct, in-memory reading of the legacy algorithm, with each registry change behind
  * a [[Semantics]] switch. Slow and simple on purpose; the engine is checked against it.
  */
object Oracle {

  private type Row = (Vector[String], String)

  /** The decision tables of `table` in `mode` with at least two distinct decisions, prepared under `semantics`. */
  def prepare(table: InMemoryTable, mode: Mode, semantics: Semantics): Vector[PreparedTable] =
    decisionTables(table, mode, semantics.missingValues)
      .map(resolveInconsistencies(_, semantics))
      .filter(_.rows.map(_._2).distinct.size > 1)

  /** The rules of every decision table, as legacy's greedy loop builds them under `semantics`.
    *
    * @throws NoSuchElementException
    *   when a row runs out of attributes before its subtable has one decision (legacy's crash on the inconsistent
    *   groups `EmptyConditionsInMcd.Legacy` leaves)
    */
  def induce(table: InMemoryTable, mode: Mode, heuristic: Heuristic, semantics: Semantics): Seq[RuleRow] =
    prepare(table, mode, semantics).flatMap(induceTable(_, heuristic, semantics.arithmetic))

  /** Whether legacy's output for `table` in `mode` depends on an MCD tie: some group it merges has two candidate
    * decisions sharing the group's highest count.
    */
  def hasMcdTie(table: InMemoryTable, mode: Mode): Boolean = mcdTieClasses(table, mode).nonEmpty

  /** Per decision attribute with an MCD tie, the decisions whose relative order legacy left undefined: groups of
    * decisions with one count, joined when a merged group ties them, each sorted by code point and the groups by their
    * first decision. Every order within each group is a possible legacy ranking; orders across groups do not matter.
    * Groups with an empty condition are skipped, as legacy never merged them.
    */
  def mcdTieClasses(table: InMemoryTable, mode: Mode): Map[String, Seq[Seq[String]]] =
    decisionTables(table, mode, MissingValuesReading.Legacy).flatMap { t =>
      val counts = decisionCounts(t.rows)
      val tied = inconsistentGroups(t.rows)
        .collect {
          case (conditions, decisions) if !conditions.contains("") =>
            val candidates = decisions.filter(_.nonEmpty)
            val top = candidates.map(counts).max
            candidates.filter(counts(_) == top).toSet
        }
        .filter(_.size > 1)
      // connected components of the tie sets
      val classes = tied.foldLeft(Vector.empty[Set[String]]) { (classes, set) =>
        val (joined, apart) = classes.partition(_.exists(set))
        apart :+ joined.foldLeft(set)(_ ++ _)
      }
      Option.when(classes.nonEmpty) {
        t.decisionAttribute -> classes.map(_.toSeq.sortBy(CodePoints(_))).sortBy(c => CodePoints(c.head))
      }
    }.toMap

  /** Mode `dt`: the last column is the decision. Mode `is`: one table per column, that column last. Rows are distinct,
    * once `missing` has said what counts as a value.
    */
  private def decisionTables(table: InMemoryTable, mode: Mode, missing: MissingValuesReading): Vector[PreparedTable] = {
    val width = table.columns.size
    val rows = missing match {
      case MissingValuesReading.Legacy   => table.rows
      case MissingValuesReading.OneValue => table.rows.map(_.map(value => if (isMissing(value)) "" else value))
    }
    def decided(row: Vector[String], decision: Int) =
      missing == MissingValuesReading.Legacy || row(decision).nonEmpty
    val decisions =
      if (width == 0) Vector.empty else if (mode == Mode.DECISION_TABLE) Vector(width - 1) else 0 until width
    decisions.toVector.map { decision =>
      val conditions = (0 until width).filter(_ != decision).toVector
      PreparedTable(
        table.columns(decision),
        conditions.map(table.columns),
        rows.filter(decided(_, decision)).map(row => (conditions.map(row), row(decision))).distinct
      )
    }
  }

  private def isMissing(value: String): Boolean =
    value.isEmpty || value == "?" || Set("missing", "null").contains(value.toLowerCase(Locale.ROOT))

  private def decisionCounts(rows: Vector[Row]): Map[String, Int] = rows.groupMapReduce(_._2)(_ => 1)(_ + _)

  /** Groups of distinct rows with equal conditions and more than one decision. */
  private def inconsistentGroups(rows: Vector[Row]): Vector[(Vector[String], Vector[String])] =
    rows.groupMap(_._1)(_._2).toVector.filter(_._2.size > 1)

  private def resolveInconsistencies(t: PreparedTable, semantics: Semantics): PreparedTable = {
    val counts = decisionCounts(t.rows)
    val tieOrder: String => (Int, String) = semantics.mcdTies match {
      case McdTies.Ranked(rankings) =>
        val ranking = rankings.getOrElse(t.decisionAttribute, Seq.empty)
        decision => (Some(ranking.indexOf(decision)).filter(_ >= 0).getOrElse(Int.MaxValue), decision)
      case McdTies.ValueAscending => decision => (0, decision)
    }
    val merged = inconsistentGroups(t.rows).collect {
      case (conditions, decisions)
          if semantics.emptyConditionsInMcd == EmptyConditionsInMcd.Resolved || !conditions.contains("") =>
        // an empty decision never competes: legacy's collect_set dropped the null
        val winner = decisions.filter(_.nonEmpty).minBy { d =>
          val (rank, value) = tieOrder(d)
          (-counts(d), rank, CodePoints(value))
        }
        conditions -> winner
    }.toMap
    t.copy(rows = t.rows.map { case (conditions, decision) =>
      conditions -> merged.getOrElse(conditions, decision)
    }.distinct)
  }

  /** The rules of one prepared table: legacy's loop adds, for each row, the best eligible condition until the subtable
    * has one decision (see [[induce]]).
    */
  def induceTable(t: PreparedTable, heuristic: Heuristic, arithmetic: Arithmetic): Seq[RuleRow] = {
    val compare = OracleScores.compare(heuristic, arithmetic) _
    val subtables = mutable.Map.empty[Vector[(Int, String)], Subtable]
    def subtable(conditions: Vector[(Int, String)]): Subtable =
      subtables.getOrElseUpdate(
        conditions,
        conditions.lastOption match {
          case None                     => new Subtable(t.rows)
          case Some((attribute, value)) => new Subtable(subtable(conditions.init).rows.filter(_._1(attribute) == value))
        }
      )

    t.rows.map { case (values, decision) =>
      var conditions = Vector.empty[(Int, String)]
      while (subtable(conditions).decisions > 1) {
        val current = subtable(conditions)
        val chosen = conditions.map(_._1).toSet
        val candidates = t.conditionAttributes.indices
          .filterNot(chosen)
          .map(attribute => attribute -> current.counts(attribute, values(attribute), decision))
          .filter { case (_, counts) => OracleScores.eligible(heuristic, counts) }
        if (candidates.isEmpty) {
          throw new NoSuchElementException(s"no condition left to separate the decisions of ${t.decisionAttribute}")
        }
        // the earliest column wins a tie
        val best = candidates.reduceLeft((best, next) => if (compare(next._2, best._2) < 0) next else best)._1
        conditions :+= (best -> values(best))
      }
      RuleRow(
        t.decisionAttribute,
        conditions.map { case (attribute, value) => t.conditionAttributes(attribute) -> value },
        decision,
        subtable(conditions).rows.size.toLong
      )
    }.distinct
  }

  /** The rows matching a condition list, with their counts per attribute computed once. */
  private final class Subtable(val rows: Vector[Row]) {
    private val byDecision = decisionCounts(rows)
    private val byAttribute = mutable.Map.empty[Int, (Map[String, Int], Map[(String, String), Int])]

    def decisions: Int = byDecision.size

    def counts(attribute: Int, value: String, decision: String): Counts = {
      val (byValue, byValueAndDecision) = byAttribute.getOrElseUpdate(
        attribute,
        (
          rows.groupMapReduce(_._1(attribute))(_ => 1)(_ + _),
          rows.groupMapReduce(row => (row._1(attribute), row._2))(_ => 1)(_ + _)
        )
      )
      Counts(
        rows.size.toLong,
        byDecision.getOrElse(decision, 0).toLong,
        byValue.getOrElse(value, 0).toLong,
        byValueAndDecision.getOrElse((value, decision), 0).toLong
      )
    }
  }

  /** Strings ordered by code point, as Spark orders them (UTF-8 bytes), not by UTF-16 unit. */
  private final case class CodePoints(value: String) extends Ordered[CodePoints] {
    def compare(that: CodePoints): Int =
      java.util.Arrays.compare(value.codePoints().toArray, that.value.codePoints().toArray)
  }
}
