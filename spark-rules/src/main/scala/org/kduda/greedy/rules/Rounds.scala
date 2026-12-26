package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.expressions.Window
import org.apache.spark.sql.functions._
import org.kduda.greedy.rules.DecisionTables.Decision
import org.kduda.greedy.rules.DecisionTables.Prepared
import org.kduda.greedy.rules.DecisionTables.RowId
import org.kduda.greedy.rules.DecisionTables.Table
import org.kduda.greedy.rules.DecisionTables.Values
import org.kduda.greedy.rules.Scores.NT
import org.kduda.greedy.rules.Scores.NTa
import org.kduda.greedy.rules.Scores.NTad
import org.kduda.greedy.rules.Scores.NTd

import scala.annotation.tailrec

/** Grows every rule of every decision table at once, one condition per round, as legacy's greedy loop does row by row.
  *
  * A rule starts from its source row and its decision d. Its subtable T is the set of rows matching its conditions,
  * identified by `node`, the conditions sorted by attribute, so rules with equal condition sets share T and its counts.
  * Rules and the rows behind the nodes, the members, both carry their values, so a round takes them apart into
  * candidates without a join. Each round counts, per node, attribute and value, the rows N(T(a)) and those with each
  * decision N(T(a),d); every rule picks its eligible candidate (its source row's value of an attribute it does not use
  * yet) with the smallest [[Scores.key]], the earliest attribute on a tie. A rule whose T(a) has only its decision is
  * finished, with support N(T(a),d); the others move to their new node. Every round's state is checkpointed afresh, so
  * the previous round's checkpoints become unreachable and the cleaners release them.
  */
private[rules] object Rounds {

  private val Attr = "attr"
  private val Value = "value"
  private val Position = "position"
  private val Rule = "rule"
  private val Node = "node"
  private val Conditions = "conditions"
  private val Best = "best"
  private val Key = "key"
  private val NewNode = "new_node"
  private val Way = "way"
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
        col(Values),
        noConditions.as(Node),
        noConditions.as(Conditions),
        col(NT),
        col(NTd)
      )
      .localCheckpoint()
    val members = prepared.rows.select(col(Table), noConditions.as(Node), col(Decision), col(Values))
    val finished = grow(prepared, heuristic, listener, round = 1, active, active.count(), members, Vector.empty)
    if (finished.isEmpty) emptyRules(prepared)
    else names(prepared, finished.reduce(_ unionByName _).distinct())
  }

  /** The empty condition list, typed `array<struct<attr int, value string>>`. */
  private def noConditions: Column = filter(array(condition(lit(0), lit(""))), _ => lit(false))

  private def condition(attr: Column, value: Column): Column = struct(attr.as(Attr), value.as(Value))

  /** The candidates of rules or members: `table`, `node`, the columns `keep`, and one row per attribute that the node
    * does not use yet, as `attr`, `value`.
    */
  private def candidates(of: DataFrame, keep: String*): DataFrame = {
    val kept = (Seq(Table, Node) ++ keep).map(col)
    of.select(kept :+ posexplode(col(Values)).as(Seq(Position, Value)): _*)
      .select(kept ++ Seq(DecisionTables.attribute(col(Position), col(Table)).as(Attr), col(Value)): _*)
      .where(!exists(col(Node), used => used.getField(Attr) === col(Attr)))
  }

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
      val next = active.join(winners(heuristic, active, members), Seq(Table, Rule), "left").localCheckpoint()
      val chosen = condition(col(s"$Best.$Attr"), col(s"$Best.$Value"))
      val done = col(s"$Best.$NTa") === col(s"$Best.$NTad")
      val (stuck, unfinished) = howMany(next, col(Best).isNull, !done)
      if (stuck > 0) failOnStuckRules(prepared, next)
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
          col(Values),
          col(NewNode).as(Node),
          concat(col(Conditions), array(chosen)).as(Conditions),
          col(s"$Best.$NTa").as(NT),
          col(s"$Best.$NTad").as(NTd)
        )
      // Rules that chose the same conditions in another order come to a new node from different ones, and find the same
      // rows whichever way they come. One way is enough; all of them would bring every row more than once.
      val ways = growing
        .groupBy(Table, NewNode)
        .agg(min(struct(col(Node), col(s"$Best.$Attr").as(Attr), col(s"$Best.$Value").as(Value))).as(Way))
        .select(col(Table), col(NewNode), col(s"$Way.*"))
      val nextMembers =
        if (unfinished == 0) members
        else
          candidates(members, Decision, Values)
            .join(ways, Seq(Table, Node, Attr, Value))
            .select(col(Table), col(NewNode).as(Node), col(Decision), col(Values))
            .localCheckpoint()
      listener.roundFinished(round, unfinished)
      grow(prepared, heuristic, listener, round + 1, nextActive, unfinished, nextMembers, finished :+ finishedNow)
    }

  /** Per active rule, its best eligible candidate: `best = struct(key, attr, value, nTa, nTad)`. */
  private def winners(heuristic: Heuristic, active: DataFrame, members: DataFrame): DataFrame = {
    // N(T(a)) is the sum of N(T(a),d) over the decisions, so the members are read and counted once
    val counts = candidates(members, Decision)
      .groupBy(Table, Node, Attr, Value, Decision)
      .agg(count(lit(1)).as(NTad))
      .withColumn(NTa, sum(col(NTad)).over(Window.partitionBy(Table, Node, Attr, Value)))
    candidates(active, Rule, Decision, NT, NTd)
      .join(counts, Seq(Table, Node, Attr, Value, Decision))
      .where(Scores.eligible(heuristic))
      .groupBy(Table, Rule)
      .agg(min(struct(Scores.key(heuristic).as(Key), col(Attr), col(Value), col(NTa), col(NTad))).as(Best))
  }

  /** How many rows of `data` meet each of two conditions, in one query. */
  private def howMany(data: DataFrame, one: Column, other: Column): (Long, Long) = {
    val counts = data.agg(count_if(one), count_if(other)).collectAsList().get(0)
    (counts.getLong(0), counts.getLong(1))
  }

  /** A rule without an eligible candidate has a subtable with two decisions and identical conditions: the prepared
    * table is inconsistent. Preparation resolves every such group (registry #10), so this guards an invariant; rows
    * handed to [[run]] without [[DecisionTables.prepare]] can still trip it.
    */
  private def failOnStuckRules(prepared: Prepared, next: DataFrame): Nothing = {
    val stuck = next.where(col(Best).isNull)
    val attributes = prepared.tables.filter(t => stuck.where(col(Table) === t.index).count() > 0)
    throw new IllegalStateException(
      s"no condition is left to separate the decisions of ${attributes.map(_.decisionAttribute).mkString(", ")}: " +
        "rows with equal conditions and different decisions remain after preparation"
    )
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
