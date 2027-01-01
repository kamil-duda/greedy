package org.kduda.greedy.rules

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.types.StringType
import org.apache.spark.sql.types.StructField
import org.apache.spark.sql.types.StructType
import org.kduda.greedy.rules.oracle.Oracle
import org.kduda.greedy.rules.oracle.Semantics
import org.kduda.greedy.rules.testing.Generators
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.InMemoryTable.literal
import org.kduda.greedy.rules.testing.ScalaCheckDefaults
import org.kduda.greedy.rules.testing.Tables
import org.kduda.greedy.rules.testing.TestSpark
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters._

class DecisionTablesSpec extends AnyFunSuite with Matchers with ScalaCheckDefaults {

  /** A prepared row: decision attribute, condition values in attribute order, decision. */
  private type PreparedRow = (String, Vector[String], String)

  /** The prepared rows, read back on the driver (test code only). */
  private def collected(prepared: DecisionTables.Prepared): Seq[PreparedRow] = {
    val attributes = prepared.tables.map(t => t.index -> t.decisionAttribute).toMap
    prepared.rows
      .collect()
      .toSeq
      .map(r => (attributes(r.getInt(0)), r.getSeq[String](3).toVector, r.getString(2)))
  }

  private def prepared(table: InMemoryTable, mode: Mode = Mode.DECISION_TABLE): Seq[PreparedRow] =
    collected(DecisionTables.prepare(Tables.dataFrame(table), mode))

  private def reference(table: InMemoryTable, mode: Mode): Seq[PreparedRow] =
    Oracle
      .prepare(table, mode, Semantics.Target)
      .flatMap(t => t.rows.map { case (conditions, decision) => (t.decisionAttribute, conditions, decision) })

  /** The decision group `A=0` ends up with. */
  private def groupZero(table: InMemoryTable): Seq[String] = prepared(table).filter(_._2 == Vector("0")).map(_._3)

  test("generated tables prepare as the reference does") {
    forAll(Generators.tables, Generators.modes) { (table, mode) =>
      prepared(table, mode) should contain theSameElementsAs reference(table, mode)
    }
  }

  test("the most common decision is counted after removing duplicate rows") {
    prepared(literal("A,D", "0,y", "0,n", "1,n", "1,n", "1,n", "2,y", "3,y")) should contain theSameElementsAs Seq(
      ("D", Vector("0"), "y"),
      ("D", Vector("1"), "n"),
      ("D", Vector("2"), "y"),
      ("D", Vector("3"), "y")
    )
  }

  test("an inconsistent group takes the globally most frequent decision") {
    prepared(literal("A,D", "0,y", "0,n", "1,n", "2,n", "3,y")) should contain theSameElementsAs Seq(
      ("D", Vector("0"), "n"),
      ("D", Vector("1"), "n"),
      ("D", Vector("2"), "n"),
      ("D", Vector("3"), "y")
    )
  }

  test("registry #2: an MCD tie goes to the smallest decision in Spark's string order (Review Focus 5)") {
    // "10" < "9" as strings
    groupZero(literal("A,D", "0,9", "0,10", "1,9", "2,10")) shouldBe Seq("10")
    // code-point order: Z < a < ą < U+FFFF < 😀
    groupZero(literal("A,D", "0,Z", "0,a", "0,ą", "0,\uFFFF", "0,😀", "1,x")) shouldBe Seq("Z")
    // UTF-8 bytes, not UTF-16 units: Java's compareTo would put 😀 (a surrogate pair) before U+FFFF
    groupZero(literal("A,D", "0,\uFFFF", "0,😀", "1,x")) shouldBe Seq("\uFFFF")
  }

  test("registry #9: a row whose decision is missing is left out, and missing values are empty") {
    prepared(
      literal("A,B,D", "0,0,y", "0,0,", "1,1,?", "2,2,NULL", "?,3,n", "4,Missing,y")
    ) should contain theSameElementsAs
      Seq(
        ("D", Vector("0", "0"), "y"),
        ("D", Vector("", "3"), "n"),
        ("D", Vector("4", ""), "y")
      )
  }

  test("registry #10: a group with an empty condition is resolved like any other") {
    // y: 2, n: 3 over the distinct rows, so the ("", 1) group takes n
    prepared(literal("A,B,D", ",1,y", ",1,n", "2,2,n", "3,3,y", "4,4,n")) should contain theSameElementsAs Seq(
      ("D", Vector("", "1"), "n"),
      ("D", Vector("2", "2"), "n"),
      ("D", Vector("3", "3"), "y"),
      ("D", Vector("4", "4"), "n")
    )
    // edge/empty-cells: the ("", 1) group takes n, which leaves one decision, so the table has no rows
    prepared(literal("A,B,D", ",1,y", ",1,n", "2,2,n")) shouldBe empty
  }

  test("an information system gives one table per column, that column last, the others in input order") {
    val result = DecisionTables.prepare(Tables.table("B,A,C", "0,0,x", "1,1,y"), Mode.INFORMATION_SYSTEM)
    result.tables shouldBe Vector(
      DecisionTables.TableSpec(0, "B", Vector(1 -> "A", 2 -> "C")),
      DecisionTables.TableSpec(1, "A", Vector(0 -> "B", 2 -> "C")),
      DecisionTables.TableSpec(2, "C", Vector(0 -> "B", 1 -> "A"))
    )
    collected(result) should contain theSameElementsAs Seq(
      ("B", Vector("0", "x"), "0"),
      ("B", Vector("1", "y"), "1"),
      ("A", Vector("0", "x"), "0"),
      ("A", Vector("1", "y"), "1"),
      ("C", Vector("0", "0"), "x"),
      ("C", Vector("1", "1"), "y")
    )
  }

  test("a decision table has the last column as decision") {
    DecisionTables.prepare(Tables.table("B,A,C", "0,0,x"), Mode.DECISION_TABLE).tables shouldBe
      Vector(DecisionTables.TableSpec(2, "C", Vector(0 -> "B", 1 -> "A")))
  }

  test("a table where every row shares its conditions with another keeps one row per group") {
    // n, y and z have three rows each, so the smallest of a group's decisions wins
    prepared(
      literal("A,D", "0,y", "0,n", "1,z", "1,n", "2,y", "2,z", "3,y", "3,n", "3,z")
    ) should contain theSameElementsAs Seq(
      ("D", Vector("0"), "n"),
      ("D", Vector("1"), "n"),
      ("D", Vector("2"), "y"),
      ("D", Vector("3"), "n")
    )
  }

  test("only the middle column of an information system has two decisions: it alone keeps its rows") {
    // A has one value; C is left with k, the most common value in both groups of equal A and B
    prepared(
      literal("A,B,C", "0,0,k", "0,1,k", "0,1,l", "0,0,m"),
      Mode.INFORMATION_SYSTEM
    ) should contain theSameElementsAs Seq(
      ("B", Vector("0", "k"), "0"),
      ("B", Vector("0", "l"), "1"),
      ("B", Vector("0", "m"), "0")
    )
  }

  test("tables with fewer than two decisions keep no rows, the others keep theirs") {
    prepared(literal("A,D", "0,y", "1,y")) shouldBe empty
    prepared(literal("A,B,D")) shouldBe empty
    // in mode is, the constant column C is a decision table with one decision; A and B keep their rows
    prepared(literal("A,B,C", "0,0,k", "1,1,k"), Mode.INFORMATION_SYSTEM).map(_._1).distinct should
      contain theSameElementsAs Seq("A", "B")
  }

  test("a table without columns has no decision tables") {
    val none = TestSpark.session.createDataFrame(java.util.List.of[Row](), StructType(Seq.empty))
    Mode.values.foreach { mode =>
      val result = DecisionTables.prepare(none, mode)
      result.tables shouldBe empty
      result.rows.count() shouldBe 0
      result.rows.columns shouldBe Array("table", "row", "decision", "vals")
    }
  }

  test("a row has its table, its number, its decision and its values, and no other row has its number") {
    val result = DecisionTables.prepare(Tables.table("A,D", "0,y", "1,n"), Mode.INFORMATION_SYSTEM)
    result.rows.schema.map(f => f.name -> f.dataType.typeName) shouldBe
      Seq("table" -> "integer", "row" -> "long", "decision" -> "string", "vals" -> "array")
    result.rows.collect().map(_.getLong(1)).distinct should have size 4
  }

  test("row ids stay the same between reads") {
    val result = DecisionTables.prepare(Tables.table("A,B,D", "0,0,y", "0,1,n", "1,0,n", "1,1,y"), Mode.DECISION_TABLE)
    collected(result) shouldBe collected(result)
    result.rows.collect().toSeq shouldBe result.rows.collect().toSeq
  }

  test("a null cell prepares exactly like an empty one (Review Focus 1)") {
    val schema = StructType(Seq("A", "B", "D").map(StructField(_, StringType, nullable = true)))
    val withNull: DataFrame = TestSpark.session.createDataFrame(
      Seq(Row(null, "0", "y"), Row("1", null, "n"), Row("1", "1", null), Row(null, "0", "n")).asJava,
      schema
    )
    val withEmpty = literal("A,B,D", ",0,y", "1,,n", "1,1,", ",0,n")
    collected(DecisionTables.prepare(withNull, Mode.INFORMATION_SYSTEM)) should contain theSameElementsAs
      prepared(withEmpty, Mode.INFORMATION_SYSTEM)
  }

  test("attribute names come back verbatim, never parsed (Review Focus 2)") {
    val names = Vector("a.b", "`x`", "c d", " padded ", "łzawienie")
    val table = InMemoryTable(names, Vector(Vector("0", "0", "0", "0", "y"), Vector("1", "0", "0", "0", "n")))
    val result = DecisionTables.prepare(Tables.dataFrame(table), Mode.INFORMATION_SYSTEM)
    result.tables.map(_.decisionAttribute) shouldBe names
    result.tables.head.conditionAttributes.map(_._2) shouldBe names.tail
    collected(result).map(_._1).distinct should contain theSameElementsAs Seq("a.b", "łzawienie")
  }
}
