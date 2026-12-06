package org.kduda.greedy.rules.testing

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.types.StringType
import org.kduda.greedy.testing.golden.InputTable
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters._

class TablesSpec extends AnyFlatSpec with Matchers {

  private def contents(table: DataFrame): Seq[Seq[Any]] = table.collect().toSeq.map(_.toSeq)

  "Tables.table" should "read every field as a string column and an empty field as \"\", not null" in {
    val table = Tables.table("A,B,D", ",0,y", "1,,")

    table.columns.toSeq shouldBe Seq("A", "B", "D")
    table.schema.fields.map(_.dataType).toSet shouldBe Set(StringType)
    contents(table) should contain theSameElementsAs Seq(Seq("", "0", "y"), Seq("1", "", ""))
  }

  it should "give a header-only table its columns and no rows" in {
    val table = Tables.table("A,B,D")

    table.columns.toSeq shouldBe Seq("A", "B", "D")
    table.count() shouldBe 0L
  }

  "Tables.fromInput" should "keep the column order and the values verbatim" in {
    val input = new InputTable(List("b", "a").asJava, List(List("x, \"y\"", "").asJava, List(" z ", "1").asJava).asJava)

    val table = Tables.fromInput(input)

    table.columns.toSeq shouldBe Seq("b", "a")
    contents(table) should contain theSameElementsAs Seq(Seq("x, \"y\"", ""), Seq(" z ", "1"))
  }
}
