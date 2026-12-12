package org.kduda.greedy.rules

import org.apache.spark.sql.Row
import org.apache.spark.sql.types.IntegerType
import org.apache.spark.sql.types.LongType
import org.apache.spark.sql.types.StringType
import org.apache.spark.sql.types.StructField
import org.apache.spark.sql.types.StructType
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
        Seq(StructField("table", IntegerType), StructField("row", LongType), StructField("decision", StringType))
      ),
      Row(1, 0L, "y"),
      Row(1, 1L, "n")
    )
    val cells = frame(
      StructType(
        Seq(
          StructField("table", IntegerType),
          StructField("row", LongType),
          StructField("attr", IntegerType),
          StructField("value", StringType)
        )
      ),
      Row(1, 0L, 0, "a"),
      Row(1, 1L, 0, "a")
    )
    val prepared = DecisionTables.Prepared(rows, cells, Vector(DecisionTables.TableSpec(1, "D", Vector(0 -> "A"))))

    Heuristic.values.foreach { heuristic =>
      withClue(s"$heuristic: ") {
        val thrown = the[IllegalStateException] thrownBy Rounds.run(prepared, heuristic, RoundListener.Silent)
        thrown.getMessage should include("D")
      }
    }
  }

  test("the listener hears every round, with the rules left unfinished, down to 0") {
    val calls = ArrayBuffer.empty[(Int, Long)]
    val t1 = Tables.table("A,B,D", "0,0,y", "0,1,y", "0,2,y", "0,3,n", "0,4,n", "1,0,n")
    // M: after round 1 only (0,0,y) is unfinished (B=0 still has (1,0,n)); round 2 adds A=0
    RuleInduction.induce(t1, Mode.DECISION_TABLE, Heuristic.M, (round, unfinished) => calls += round -> unfinished)
    calls.toSeq shouldBe Seq(1 -> 1L, 2 -> 0L)
  }

  test("empty values come out as empty strings, never null or the text null") {
    val rules = RuleInduction
      .induce(Tables.table("A,B,D", ",0,y", ",1,", "1,0,n"), Mode.DECISION_TABLE, Heuristic.M)
      .collect()
      .toSeq
    val values = rules.flatMap(_.getSeq[Row](1).map(_.getString(1)))
    val decisions = rules.map(_.getString(2))
    values should contain("")
    decisions should contain("")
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
