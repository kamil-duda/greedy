package org.kduda.greedy.rules

import org.apache.spark.sql.Row
import org.apache.spark.sql.types.ArrayType
import org.apache.spark.sql.types.IntegerType
import org.apache.spark.sql.types.LongType
import org.apache.spark.sql.types.StringType
import org.kduda.greedy.rules.testing.TestSpark
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters._

class JdbcRulesSpec extends AnyFunSuite with Matchers {

  private val columns = Array("a.b", "`x`", "d")

  test("a rule is stored with positions for names, its conditions in the order they were chosen") {
    val rules = TestSpark.session.createDataFrame(
      Seq(
        Row("d", Seq(Row("`x`", "2"), Row("a.b", "")), "y", 3L),
        Row("a.b", Seq(Row("d", "n")), "1", 1L)
      ).asJava,
      RuleColumns.schema
    )

    val stored = JdbcRules.stored(rules, columns, runId = 5, ownerId = 9)

    stored.schema.map(field => field.name -> field.dataType).map {
      case (name, ArrayType(element, _)) => name -> Seq(element)
      case (name, other)                 => name -> other
    } shouldBe Seq(
      "run_id" -> LongType,
      "owner_id" -> LongType,
      "decision_attr" -> IntegerType,
      "condition_attrs" -> Seq(IntegerType),
      "condition_values" -> Seq(StringType),
      "decision" -> StringType,
      "support" -> LongType,
      "length" -> IntegerType
    )
    stored.collect().map(_.toSeq).toSet shouldBe Set(
      Seq[Any](5L, 9L, 2, Seq(1, 0), Seq("2", ""), "y", 3L, 2),
      Seq[Any](5L, 9L, 0, Seq(2), Seq("n"), "1", 1L, 1)
    )
  }

  test("rules are written in rewritten batches, and errors do not quote them") {
    def options(url: String) = JdbcRules.options(new JdbcSource(url, "writer", "test-only", 5000), batchSize = 2000)

    options("jdbc:postgresql://db:5432/greedy") shouldBe Map(
      "url" -> "jdbc:postgresql://db:5432/greedy?reWriteBatchedInserts=true&logServerErrorDetail=false",
      "user" -> "writer",
      "password" -> "test-only",
      "driver" -> "org.postgresql.Driver",
      "dbtable" -> "rules",
      "batchsize" -> "2000"
    )
    options("jdbc:postgresql://db/greedy?ssl=true")("url") shouldBe
      "jdbc:postgresql://db/greedy?ssl=true&reWriteBatchedInserts=true&logServerErrorDetail=false"
  }
}
