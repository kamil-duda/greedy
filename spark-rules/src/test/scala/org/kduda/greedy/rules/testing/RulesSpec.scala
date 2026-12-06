package org.kduda.greedy.rules.testing

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.kduda.greedy.rules.RuleColumns
import org.kduda.greedy.testing.golden.LegacyCondition
import org.kduda.greedy.testing.golden.LegacyRul
import org.kduda.greedy.testing.golden.LegacyRule
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters._

class RulesSpec extends AnyFlatSpec with Matchers {

  /** A rules DataFrame of [[RuleColumns.schema]]; conditions as `(attribute, value)` in stored order. */
  private def rules(rows: (String, Seq[(String, String)], String, Long)*): DataFrame = {
    val data = rows.map { case (decisionAttribute, conditions, decision, support) =>
      Row(decisionAttribute, conditions.map { case (attribute, value) => Row(attribute, value) }, decision, support)
    }
    TestSpark.session.createDataFrame(data.asJava, RuleColumns.schema)
  }

  "Rules.render" should "keep the conditions in their stored order" in {
    Rules.render(rules(("D", Seq("B" -> "0", "A" -> "0"), "y", 1L))) shouldBe Seq("B=0 & A=0 => D=y [1]")
  }

  it should "list the rules of every decision attribute together, sorted" in {
    val mixed = rules(
      ("E", Seq("A" -> "1"), "x", 2L),
      ("D", Seq("B" -> "0", "A" -> "0"), "y", 1L),
      ("D", Seq("A" -> "1"), "n", 3L)
    )

    Rules.render(mixed) shouldBe Seq("A=1 => D=n [3]", "A=1 => E=x [2]", "B=0 & A=0 => D=y [1]")
  }

  it should "print an empty condition value and an empty decision as null, as legacy did" in {
    val withEmpty = rules(("D", Seq("A" -> "", "B" -> "0"), "y", 1L), ("D", Seq("B" -> "1"), "", 1L))

    Rules.render(withEmpty) shouldBe Seq("A=null & B=0 => D=y [1]", "B=1 => D=null [1]")
  }

  "Rules.toLegacy" should "map empty values to null the same way, keeping condition order and support" in {
    val withEmpty = rules(("D", Seq("B" -> "0", "A" -> ""), "y", 4L), ("D", Seq("B" -> "1"), "", 1L))

    Rules.toLegacy(withEmpty).sortBy(_.getSupport) shouldBe Seq(
      new LegacyRule(List(new LegacyCondition("B", "1")).asJava, "D", "null", 1L),
      new LegacyRule(List(new LegacyCondition("B", "0"), new LegacyCondition("A", "null")).asJava, "D", "y", 4L)
    )
  }

  it should "render as the legacy rule lines of the golden .rul files" in {
    val withEmpty = rules(("D", Seq("B" -> "0", "A" -> ""), "y", 4L))

    LegacyRul.INSTANCE.render(Rules.toLegacy(withEmpty).asJava) shouldBe "(B=0)&(A=null)=>(D=y[4]) 4\n"
  }
}
