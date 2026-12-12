package org.kduda.greedy.rules.behaviours

import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.oracle.Oracle
import org.kduda.greedy.rules.oracle.PreparedTable
import org.kduda.greedy.rules.oracle.Semantics
import org.kduda.greedy.rules.testing.Generators
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.Inducer
import org.kduda.greedy.rules.testing.RuleRow
import org.kduda.greedy.rules.testing.ScalaCheckDefaults

/** Properties every rule set has, on generated tables, checked against the reference preparation of each table under
  * `reference`: the semantics the inducer is expected to follow. Only tables `admits` accepts are checked.
  *
  * Registry #1 (rules are condition sets) holds by construction, so the check below needs no de-duplication step. Take
  * two rules of one decision table with the same condition set S, grown from rows r1 and r2. Both rows match S and the
  * rows matching S share one decision, so both rules start from the whole table with the same decision. Suppose they
  * agree on their first i conditions: then they have the same subtable T and decision d. Each takes as its next
  * condition its best candidate, and that condition is in S. Both rows match S, so each rule's choice is a candidate
  * for the other rule too, and a candidate's score depends only on T, d and the condition. Under the total order
  * (score, then attribute index; S has one value per attribute) each choice is at least as good as the other: they are
  * the same condition. So the two rules choose the same conditions in the same order and are one rule, which the
  * engine's `distinct` keeps once.
  */
abstract class RulePropertiesBehaviour(
    inducer: Inducer,
    reference: Semantics,
    admits: (InMemoryTable, Mode) => Boolean = (_, _) => true
) extends InducerSuite(inducer)
    with ScalaCheckDefaults {

  test("rules hold on the prepared table, count their rows as support, cover every row and never repeat") {
    forAll(Generators.tables, Generators.modes, Generators.heuristics) { (table, mode, heuristic) =>
      whenever(admits(table, mode)) {
        val prepared = Oracle.prepare(table, mode, reference)
        if (prepared.exists(p => !consistent(p))) {
          // legacy semantics left an inconsistent group, and induction fails on its rows
          val thrown = intercept[Exception](inducer.rules(table, mode, heuristic))
          inducer.inconsistentTableFailure.isInstance(thrown) shouldBe true
        } else {
          val rules = inducer.rules(table, mode, heuristic)
          rules.map(_.decisionAttribute).toSet.subsetOf(prepared.map(_.decisionAttribute).toSet) shouldBe true
          prepared.foreach(p => check(p, rules.filter(_.decisionAttribute == p.decisionAttribute)))
        }
      }
    }
  }

  private def consistent(p: PreparedTable): Boolean =
    p.rows.groupBy(_._1).values.forall(_.map(_._2).distinct.size == 1)

  private def check(p: PreparedTable, rules: Seq[RuleRow]): Unit = {
    rules.foreach { rule =>
      withClue(s"$rule on $p: ") {
        val attributes = rule.conditions.map(_._1)
        attributes.distinct shouldBe attributes
        attributes should not contain p.decisionAttribute
        p.conditionAttributes should contain allElementsOf attributes
        rule.conditions.size should (be >= 1 and be <= p.conditionAttributes.size)
        val matching = p.rows.filter(row => matches(p, rule, row._1))
        matching.map(_._2).distinct shouldBe Vector(rule.decision)
        rule.support shouldBe matching.size.toLong
      }
    }
    p.rows.foreach { case (conditions, decision) =>
      withClue(s"row $conditions -> $decision of $p: ") {
        rules.exists(rule => rule.decision == decision && matches(p, rule, conditions)) shouldBe true
      }
    }
    withClue("registry #1: rules sharing a condition set and decision: ") {
      val keys = rules.map(rule => (rule.conditions.toSet, rule.decision))
      keys.distinct.size shouldBe keys.size
    }
  }

  private def matches(p: PreparedTable, rule: RuleRow, conditions: Vector[String]): Boolean =
    rule.conditions.forall { case (attribute, value) =>
      conditions(p.conditionAttributes.indexOf(attribute)) == value
    }
}
