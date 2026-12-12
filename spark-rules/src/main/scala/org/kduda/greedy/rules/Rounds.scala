package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.functions._
import org.kduda.greedy.rules.DecisionTables.Attr
import org.kduda.greedy.rules.DecisionTables.Decision
import org.kduda.greedy.rules.DecisionTables.Prepared
import org.kduda.greedy.rules.DecisionTables.RowId
import org.kduda.greedy.rules.DecisionTables.Table
import org.kduda.greedy.rules.DecisionTables.Value
import org.kduda.greedy.rules.Scores.NT
import org.kduda.greedy.rules.Scores.NTa
import org.kduda.greedy.rules.Scores.NTad
import org.kduda.greedy.rules.Scores.NTd

import scala.annotation.tailrec

/** Grows every rule of every decision table at once, one condition per round, as legacy's greedy loop does row by row.
  *
  * A rule starts from its source row and its decision d. Its subtable T is the set of rows matching its conditions,
  * identified by `node`, the conditions sorted by attribute, so rules with equal condition sets share T and its counts.
  * Each round counts, per node, attribute and value, the rows N(T(a)) and those with each decision N(T(a),d); every
  * rule picks its eligible candidate (its source row's value of an attribute it does not use yet) with the smallest
  * [[Scores.key]], the earliest attribute on a tie. A rule whose T(a) has only its decision is finished, with support
  * N(T(a),d); the others move to their new node. Every round's state is checkpointed afresh, so the previous round's
  * checkpoints become unreachable and the cleaners release them.
  */
private[rules] object Rounds {

  private val Rule = "rule"
  private val Node = "node"
  private val Conditions = "conditions"
  private val Best = "best"
  private val Key = "key"
  private val NewNode = "new_node"
  private val Support = "support"

  def run(prepared: Prepared, heuristic: Heuristic, listener: RoundListener): DataFrame = {
    val totals = prepared.rows.groupBy(Table).agg(count(lit(1)).as(NT))
    val decisionTotals = prepared.rows.groupBy(Table, Decision).agg(count(lit(1)).as(NTd))
    val active = prepared.rows
      .withColumnRenamed(RowId, Rule)
      .join(totals, Seq(Table))
      .join(decisionTotals, Seq(Table, Decision))
      .select(
        col(Table),
        col(Rule),
        col(Decision),
        noConditions.as(Node),
        noConditions.as(Conditions),
        col(NT),
        col(NTd)
      )
      .localCheckpoint()
    val members = prepared.rows.select(col(Table), noConditions.as(Node), col(RowId)).localCheckpoint()
    val finished = grow(prepared, heuristic, listener, round = 1, active, active.count(), members, Vector.empty)
    if (finished.isEmpty) emptyRules(prepared)
    else names(prepared, finished.reduce(_ unionByName _).distinct())
  }

  /** The empty condition list, typed `array<struct<attr int, value string>>`. */
  private def noConditions: Column = filter(array(condition(lit(0), lit(""))), _ => lit(false))

  private def condition(attr: Column, value: Column): Column = struct(attr.as(Attr), value.as(Value))

  @tailrec
  private def grow(
      prepared: Prepared,
      heuristic: Heuristic,
      listener: RoundListener,
      round: Int,
      active: DataFrame,
      activeCount: Long,
      members: DataFrame,
      finished: Vector[DataFrame]
  ): Vector[DataFrame] =
    if (activeCount == 0) finished
    else {
      val next = active.join(winners(prepared, heuristic, active, members), Seq(Table, Rule), "left").localCheckpoint()
      failOnStuckRules(prepared, next)

      val chosen = condition(col(s"$Best.$Attr"), col(s"$Best.$Value"))
      val done = col(s"$Best.$NTa") === col(s"$Best.$NTad")
      val finishedNow = next
        .where(done)
        .select(
          col(Table),
          concat(col(Conditions), array(chosen)).as(Conditions),
          col(Decision),
          col(s"$Best.$NTad").as(Support)
        )
        .localCheckpoint()
      val growing = next.where(!done).withColumn(NewNode, array_sort(concat(col(Node), array(chosen))))
      val nextActive = growing
        .select(
          col(Table),
          col(Rule),
          col(Decision),
          col(NewNode).as(Node),
          concat(col(Conditions), array(chosen)).as(Conditions),
          col(s"$Best.$NTa").as(NT),
          col(s"$Best.$NTad").as(NTd)
        )
        .localCheckpoint()
      val transitions = growing
        .select(col(Table), col(Node), col(s"$Best.$Attr").as(Attr), col(s"$Best.$Value").as(Value), col(NewNode))
        .distinct()
      // cells first: at most members × attributes rows, then at most one transition each; a row may reach one new node
      // from two nodes, hence the distinct
      val nextMembers = members
        .join(prepared.cells, Seq(Table, RowId))
        .join(transitions, Seq(Table, Node, Attr, Value))
        .select(col(Table), col(NewNode).as(Node), col(RowId))
        .distinct()
        .localCheckpoint()
      val unfinished = nextActive.count()
      listener.roundFinished(round, unfinished)
      grow(prepared, heuristic, listener, round + 1, nextActive, unfinished, nextMembers, finished :+ finishedNow)
    }

  /** Per active rule, its best eligible candidate: `best = struct(key, attr, value, nTa, nTad)`. */
  private def winners(prepared: Prepared, heuristic: Heuristic, active: DataFrame, members: DataFrame): DataFrame = {
    val byDecision = members
      .join(prepared.cells, Seq(Table, RowId))
      .join(prepared.rows, Seq(Table, RowId))
      .groupBy(Table, Node, Attr, Value, Decision)
      .agg(count(lit(1)).as(NTad))
    val byValue = byDecision.groupBy(Table, Node, Attr, Value).agg(sum(col(NTad)).as(NTa))
    active
      .join(prepared.cells.withColumnRenamed(RowId, Rule), Seq(Table, Rule))
      .where(!exists(col(Conditions), c => c.getField(Attr) === col(Attr)))
      .join(byValue, Seq(Table, Node, Attr, Value))
      .join(byDecision, Seq(Table, Node, Attr, Value, Decision))
      .where(Scores.eligible(heuristic))
      .groupBy(Table, Rule)
      .agg(min(struct(Scores.key(heuristic).as(Key), col(Attr), col(Value), col(NTa), col(NTad))).as(Best))
  }

  /** A rule without an eligible candidate has a subtable with two decisions and identical conditions: the prepared
    * table is inconsistent. Preparation resolves every such group (registry #10), so this guards an invariant; rows
    * handed to [[run]] without [[DecisionTables.prepare]] can still trip it.
    */
  private def failOnStuckRules(prepared: Prepared, next: DataFrame): Unit = {
    val stuck = next.where(col(Best).isNull)
    if (stuck.count() > 0) {
      val attributes = prepared.tables.filter(t => stuck.where(col(Table) === t.index).count() > 0)
      throw new IllegalStateException(
        s"no condition is left to separate the decisions of ${attributes.map(_.decisionAttribute).mkString(", ")}: " +
          "rows with equal conditions and different decisions remain after preparation"
      )
    }
  }

  /** The finished rules in [[RuleColumns]]: positions mapped to the attribute names through literal arrays. */
  private def names(prepared: Prepared, rules: DataFrame): DataFrame = {
    val width = prepared.tables.flatMap(t => t.index +: t.conditionAttributes.map(_._1)).max + 1
    val byPosition = Array.fill(width)("")
    prepared.tables.foreach { t =>
      byPosition(t.index) = t.decisionAttribute
      t.conditionAttributes.foreach { case (position, name) => byPosition(position) = name }
    }
    val namesArray = array(byPosition.toSeq.map(lit): _*)
    def name(position: Column): Column = coalesce(element_at(namesArray, position + 1), lit(""))
    rules.select(
      name(col(Table)).as(RuleColumns.DecisionAttribute),
      transform(
        col(Conditions),
        c =>
          struct(
            name(c.getField(Attr)).as(RuleColumns.Attribute),
            coalesce(c.getField(Value), lit("")).as(RuleColumns.Value)
          )
      ).as(RuleColumns.Conditions),
      coalesce(col(Decision), lit("")).as(RuleColumns.Decision),
      coalesce(col(Support), lit(0L)).as(RuleColumns.Support)
    )
  }

  private def emptyRules(prepared: Prepared): DataFrame =
    prepared.rows.sparkSession.createDataFrame(java.util.Collections.emptyList[Row](), RuleColumns.schema)
}
