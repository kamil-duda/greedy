package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.expressions.Window
import org.apache.spark.sql.functions._
import org.apache.spark.sql.types.LongType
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
  * A rule starts from its source row and its decision d. Its subtable T is the set of rows matching its conditions, and
  * rules of a table with equal condition sets share T and its counts: they are at the same node, which is a number. The
  * members are the rows behind the nodes. Rules and members carry their values, without those that their node has a
  * condition on, so a round takes them apart into candidates without a join. Each round counts, per node, position and
  * value, the rows N(T(a)) and those with each decision N(T(a),d); every rule picks its eligible candidate (its source
  * row's value of an attribute it does not use yet) with the smallest [[Scores.key]], the earliest attribute on a tie.
  * A rule whose T(a) has only its decision is finished, with support N(T(a),d); the others move to their new node.
  * Every round's state is checkpointed afresh, so the previous round's checkpoints become unreachable and the cleaners
  * release them.
  *
  * An attribute is known by its position among the values until the rules get their names. A value that is null is one
  * the node uses; a missing value is the empty text and a value like any other (registry #9).
  */
private[rules] object Rounds {

  private val Position = "position"
  private val Value = "value"
  private val Rule = "rule"
  private val Node = "node"
  private val Conditions = "conditions"
  private val Best = "best"
  private val Key = "key"
  private val ConditionSet = "condition_set"
  private val NewNode = "new_node"
  private val Way = "way"
  private val Turns = "turns"
  private val Support = "support"

  def run(prepared: Prepared, heuristic: Heuristic, listener: RoundListener): DataFrame = {
    val totals = prepared.rows.groupBy(Table).agg(count(lit(1)).as(NT))
    val decisionTotals = prepared.rows.groupBy(Table, Decision).agg(count(lit(1)).as(NTd))
    // every table starts as one node; a row is in one table only, so its number is the number of its rule
    val root = col(Table).cast(LongType).as(Node)
    val active = prepared.rows
      .withColumnRenamed(RowId, Rule)
      .join(totals, Seq(Table))
      .join(decisionTotals, Seq(Table, Decision))
      .select(col(Table), col(Rule), col(Decision), col(Values), root, noConditions.as(Conditions), col(NT), col(NTd))
      .localCheckpoint()
    val members = prepared.rows.select(root, col(Decision), col(Values))
    val finished = grow(prepared, heuristic, listener, round = 1, active, active.count(), members, Vector.empty)
    if (finished.isEmpty) emptyRules(prepared)
    else names(prepared, finished.reduce(_ unionByName _).distinct())
  }

  /** The empty condition list, typed `array<struct<position int, value string>>`. */
  private def noConditions: Column = filter(array(condition(lit(0), lit(""))), _ => lit(false))

  private def condition(position: Column, value: Column): Column = struct(position.as(Position), value.as(Value))

  /** The candidates of rules or members: `node`, the columns `keep`, and one row per value that is left, as `position`,
    * `value`.
    */
  private def candidates(of: DataFrame, keep: String*): DataFrame =
    of.select((Node +: keep).map(col) :+ posexplode(col(Values)).as(Seq(Position, Value)): _*)
      .where(col(Value).isNotNull)

  /** The values without the one at `position`, which the node uses from now on. */
  private def without(position: Column): Column = transform(col(Values), (value, at) => when(at =!= position, value))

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
      val next = active.join(winners(heuristic, active, members), Seq(Rule), "left").localCheckpoint()
      val done = col(s"$Best.$NTa") === col(s"$Best.$NTad")
      val (stuck, unfinished) = howMany(next, col(Best).isNull, !done)
      if (stuck > 0) failOnStuckRules(prepared, next)
      val longer = concat(col(Conditions), array(condition(col(s"$Best.$Position"), col(s"$Best.$Value"))))
      val finishedNow = next
        .where(done)
        .select(col(Table), longer.as(Conditions), col(Decision), col(s"$Best.$NTad").as(Support))
        .localCheckpoint()
      val (nextActive, nextMembers) =
        if (unfinished == 0) (active, members)
        else moved(next.where(!done).withColumn(Conditions, longer), members)
      listener.roundFinished(round, unfinished)
      grow(prepared, heuristic, listener, round + 1, nextActive, unfinished, nextMembers, finished :+ finishedNow)
    }

  /** The unfinished rules, with the condition they chose, and the members at their new nodes. */
  private def moved(growing: DataFrame, members: DataFrame): (DataFrame, DataFrame) = {
    val nodes = newNodes(growing.select(Table, Node, s"$Best.$Position", s"$Best.$Value", Conditions)).localCheckpoint()
    val active = growing
      .withColumn(ConditionSet, array_sort(col(Conditions)))
      .join(nodes.select(Table, ConditionSet, NewNode), Seq(Table, ConditionSet))
      .select(
        col(Table),
        col(Rule),
        col(Decision),
        without(col(s"$Best.$Position")).as(Values),
        col(NewNode).as(Node),
        col(Conditions),
        col(s"$Best.$NTa").as(NT),
        col(s"$Best.$NTad").as(NTd)
      )
      .localCheckpoint()
    // A row goes on by the values that some rule of its node chose. Taking those alone out of it, and not every value it
    // has left, keeps the rows few that carry all their values to the join; those of nodes without a rule drop out
    val turns = nodes.groupBy(col(s"$Way.$Node").as(Node)).agg(collect_set(col(s"$Way.$Position")).as(Turns))
    val behind = members
      .join(turns, Seq(Node))
      .select(col(Node), col(Decision), col(Values), explode(col(Turns)).as(Position))
      .withColumn(Value, col(Values).getItem(col(Position)))
      .join(nodes.select(s"$Way.*", NewNode), Seq(Node, Position, Value))
      .select(col(NewNode).as(Node), col(Decision), without(col(Position)).as(Values))
      .localCheckpoint()
    (active, behind)
  }

  /** The nodes of the next round, one per table and set of conditions: `table`, `condition_set`, the number `new_node`,
    * and `way`, the node, position and value to come from.
    *
    * Rules that chose the same conditions in another order come to a new node from different ones, and find the same
    * rows whichever way they come. One way is enough; all of them would bring every row more than once.
    *
    * @param growing
    *   the unfinished rules: `table`, `node`, `position` and `value` of the condition chosen last, `conditions` with it
    */
  private[rules] def newNodes(growing: DataFrame): DataFrame =
    growing
      .groupBy(col(Table), array_sort(col(Conditions)).as(ConditionSet))
      .agg(min(struct(col(Node), col(Position), col(Value))).as(Way))
      .withColumn(NewNode, monotonically_increasing_id())

  /** Per active rule, its best eligible candidate: `best = struct(key, position, value, nTa, nTad)`. */
  private def winners(heuristic: Heuristic, active: DataFrame, members: DataFrame): DataFrame = {
    // N(T(a)) is the sum of N(T(a),d) over the decisions, so the members are read and counted once
    val counts = candidates(members, Decision)
      .groupBy(Node, Position, Value, Decision)
      .agg(count(lit(1)).as(NTad))
      .withColumn(NTa, sum(col(NTad)).over(Window.partitionBy(Node, Position, Value)))
    candidates(active, Rule, Decision, NT, NTd)
      .join(counts, Seq(Node, Position, Value, Decision))
      .where(Scores.eligible(heuristic))
      .groupBy(Rule)
      .agg(min(struct(Scores.key(heuristic).as(Key), col(Position), col(Value), col(NTa), col(NTad))).as(Best))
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
            name(DecisionTables.attribute(c.getField(Position), col(Table))).as(RuleColumns.Attribute),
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
