package org.kduda.greedy.rules

import org.apache.spark.sql.Row
import org.apache.spark.sql.types.ArrayType
import org.apache.spark.sql.types.IntegerType
import org.apache.spark.sql.types.LongType
import org.apache.spark.sql.types.StringType
import org.apache.spark.sql.types.StructField
import org.apache.spark.sql.types.StructType
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.rules.testing.Tables
import org.kduda.greedy.rules.testing.TestSpark
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters._

class RoundsSpec extends AnyFunSuite with Matchers {

  private def frame(schema: StructType, rows: Row*) = TestSpark.session.createDataFrame(rows.asJava, schema)

  test("a prepared table that is still inconsistent fails, naming its decision attribute") {
    val rows = frame(
      StructType(
        Seq(
          StructField("table", IntegerType),
          StructField("row", LongType),
          StructField("decision", StringType),
          StructField("vals", ArrayType(StringType))
        )
      ),
      Row(1, 0L, "y", Seq("a")),
      Row(1, 1L, "n", Seq("a"))
    )
    val prepared = DecisionTables.Prepared(rows, Vector(DecisionTables.TableSpec(1, "D", Vector(0 -> "A"))))

    Heuristic.values.foreach { heuristic =>
      withClue(s"$heuristic: ") {
        val thrown = the[IllegalStateException] thrownBy Rounds.run(prepared, heuristic, RoundListener.Silent)
        thrown.getMessage should include("D")
      }
    }
  }

  test("rules that reach the same conditions in another order share their rows, each counted once") {
    // After two rounds the first row is at A=0, B=0 and the second at B=0, A=0, with the same two rows behind both. If
    // each way brought these rows along, the third round would count every one twice.
    val table = Tables.table(
      "A,B,C,D",
      Seq("0,0,0,y", "0,0,1,n", "0,1,1,y", "0,2,0,y", "0,1,0,n", "1,0,0,n", "2,0,1,n", "1,0,1,y"): _*
    )
    val rules = Rules.render(RuleInduction.induce(table, Mode.DECISION_TABLE, Heuristic.M))
    rules should contain allOf ("A=0 & B=0 & C=0 => D=y [1]", "B=0 & A=0 & C=1 => D=n [1]")
  }

  test("rules of a table with the same conditions are at one node, in whichever order they chose them") {
    val growing = TestSpark.session.sql(
      """select * from values
        |  (1, 10L, 1, 'b', array(struct(0 as position, 'a' as value), struct(1 as position, 'b' as value))),
        |  (1, 11L, 0, 'a', array(struct(1 as position, 'b' as value), struct(0 as position, 'a' as value))),
        |  (1, 10L, 2, 'b', array(struct(0 as position, 'a' as value), struct(2 as position, 'b' as value))),
        |  (2, 12L, 1, 'b', array(struct(0 as position, 'a' as value), struct(1 as position, 'b' as value)))
        |  as growing(table, node, position, value, conditions)""".stripMargin
    )
    val nodes = Rounds.newNodes(growing).select("table", "way.node", "way.position", "new_node").collect().toSeq
    nodes.map(n => (n.getInt(0), n.getLong(1), n.getInt(2))) should contain theSameElementsAs
      Seq((1, 10L, 1), (1, 10L, 2), (2, 12L, 1))
    nodes.map(_.getLong(3)).distinct should have size 3
  }

  test("a missing value is a condition like any other, also as the last one that is left") {
    // both rows need all of their values, and the last one is missing in the first row
    val table = Tables.table("A,B,D", "0,,y", "0,1,n", "1,,n")
    Rules.render(RuleInduction.induce(table, Mode.DECISION_TABLE, Heuristic.M)) should contain theSameElementsAs
      Seq("A=0 & B=null => D=y [1]", "B=1 => D=n [1]", "A=1 => D=n [1]")
  }

  test("the listener hears every round, with the rules left unfinished, down to 0") {
    val calls = ArrayBuffer.empty[(Int, Long)]
    val t1 = Tables.table("A,B,D", "0,0,y", "0,1,y", "0,2,y", "0,3,n", "0,4,n", "1,0,n")
    // M: after round 1 only (0,0,y) is unfinished (B=0 still has (1,0,n)); round 2 adds A=0
    RuleInduction.induce(t1, Mode.DECISION_TABLE, Heuristic.M, (round, unfinished) => calls += round -> unfinished)
    calls.toSeq shouldBe Seq(1 -> 1L, 2 -> 0L)
  }

  test("missing values come out as empty strings, never null or the text null") {
    val rules = RuleInduction
      .induce(Tables.table("A,B,D", ",0,y", "NULL,1,z", "1,0,n"), Mode.DECISION_TABLE, Heuristic.M)
      .collect()
      .toSeq
    val values = rules.flatMap(_.getSeq[Row](1).map(_.getString(1)))
    val decisions = rules.map(_.getString(2))
    values should contain("")
    (values ++ decisions) should not contain "null"
    (values ++ decisions).foreach(_ should not be null)
  }

  test("tables without rules run no round") {
    val calls = ArrayBuffer.empty[(Int, Long)]
    RuleInduction
      .induce(Tables.table("A,D", "0,y", "1,y"), Mode.DECISION_TABLE, Heuristic.M, (r, u) => calls += r -> u)
      .count() shouldBe 0
    calls shouldBe empty
  }
}
