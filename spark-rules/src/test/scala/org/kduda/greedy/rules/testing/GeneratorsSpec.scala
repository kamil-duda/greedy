package org.kduda.greedy.rules.testing

import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.oracle.Oracle
import org.scalacheck.Gen
import org.scalacheck.rng.Seed
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

class GeneratorsSpec extends AnyFunSuite with Matchers {

  private def samples[T](gen: Gen[T], count: Int = 200): Seq[T] =
    Iterator
      .iterate(Seed(20261206L))(_.next)
      .map(seed => gen.pureApply(Gen.Parameters.default, seed))
      .take(count)
      .toSeq

  private val tables = samples(Generators.tables)

  test("tables have condition columns c1..cK and the decision d, and every row has a value per column") {
    tables.foreach { table =>
      table.columns.last shouldBe "d"
      table.columns.init shouldBe (1 until table.columns.size).map(i => s"c$i").toVector
      table.columns.size should (be >= 2 and be <= 6)
      table.rows.size should be <= 40
      table.rows.foreach(_.size shouldBe table.columns.size)
    }
  }

  /** Written in the ways a file may leave a value out. */
  private val missing = Set("", "?", "NULL", "missing")

  test("tables draw conditions from 0-3 and decisions from a-c, at most four values per column") {
    tables.foreach { table =>
      table.columns.indices.foreach { column =>
        val values = table.rows.map(_(column)).filterNot(missing).distinct
        values.size should be <= (if (column == table.columns.size - 1) 3 else 4)
        val allowed = if (column == table.columns.size - 1) Set("a", "b", "c") else Set("0", "1", "2", "3")
        allowed should contain allElementsOf values
      }
    }
  }

  test("200 tables include zero rows, duplicate rows, every kind of missing value and MCD ties") {
    tables.exists(_.rows.isEmpty) shouldBe true
    tables.exists(table => table.rows.distinct.size < table.rows.size) shouldBe true
    missing.foreach { text =>
      tables.exists(_.rows.exists(_.init.contains(text))) shouldBe true
      tables.exists(_.rows.exists(_.last == text)) shouldBe true
    }
    tables.exists(table => Oracle.hasMcdTie(table, Mode.DECISION_TABLE)) shouldBe true
  }

  private val wideTables = samples(Generators.wideTables)

  test("wide tables have 1-7 condition columns and a decision, distinct names from the awkward ones, up to 120 rows") {
    wideTables.foreach { table =>
      table.columns.size should (be >= 2 and be <= 8)
      table.columns.distinct shouldBe table.columns
      Generators.AwkwardNames should contain allElementsOf table.columns
      table.rows.size should be <= 120
      table.rows.foreach(_.size shouldBe table.columns.size)
    }
    wideTables.map(_.columns.size).max shouldBe 8
  }

  test("wide tables draw values from the awkward ones, at most four per column") {
    wideTables.foreach { table =>
      table.columns.indices.foreach { column =>
        val values = table.rows.map(_(column)).filterNot(missing).distinct
        values.size should be <= 4
        Generators.AwkwardValues should contain allElementsOf values
      }
    }
  }

  test("200 wide tables include missing values, MCD ties, 9 beside 10 and U+FFFF beside an emoji in one column") {
    def columns(table: InMemoryTable) = table.columns.indices.map(c => table.rows.map(_(c)).toSet)
    missing.foreach(text => wideTables.exists(_.rows.exists(_.contains(text))) shouldBe true)
    wideTables.exists(table => Oracle.hasMcdTie(table, Mode.DECISION_TABLE)) shouldBe true
    wideTables.exists(columns(_).exists(values => values("9") && values("10"))) shouldBe true
    wideTables.exists(columns(_).exists(values => values("\uFFFF") && values("\uD83D\uDE00"))) shouldBe true
  }

  test("counts are consistent") {
    samples(Generators.counts, 1000).foreach { c =>
      withClue(s"$c: ") {
        c.nTad should be >= 1L
        c.nTad should be <= math.min(c.nTa, c.nTd)
        (c.nTa - c.nTad) should be <= (c.nT - c.nTd)
        c.nTa should be <= c.nT
      }
    }
  }

  test("modes and heuristics cover every value") {
    samples(Generators.modes).toSet shouldBe Mode.values.toSet
    samples(Generators.heuristics).toSet shouldBe org.kduda.greedy.rules.Heuristic.values.toSet
  }

  test("the number of successful property checks comes from greedy.scalacheck.tests") {
    Generators.minSuccessful shouldBe sys.props.get("greedy.scalacheck.tests").map(_.toInt).getOrElse(25)
  }
}
