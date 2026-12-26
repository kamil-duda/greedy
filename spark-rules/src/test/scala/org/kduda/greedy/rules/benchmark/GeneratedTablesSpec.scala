package org.kduda.greedy.rules.benchmark

import org.kduda.greedy.rules.testing.TestSpark
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

class GeneratedTablesSpec extends AnyFunSuite with Matchers {

  private def rows(count: Long, columns: Int, seed: Long): Seq[Seq[String]] =
    GeneratedTables.table(TestSpark.session, count, columns, seed).collect().toSeq.map(_.toSeq.map(_.toString))

  test("a table has the rows and columns asked for, and is the same for the same seed") {
    val table = rows(200, 10, seed = 1)
    table should have size 200
    all(table.map(_.size)) shouldBe 10
    rows(200, 10, seed = 1) should contain theSameElementsAs table
    rows(200, 10, seed = 2) should not(contain theSameElementsAs table)
  }

  test("more rows or columns leave the others as they are") {
    val table = rows(100, 6, seed = 1)
    rows(300, 6, seed = 1) should contain allElementsOf table
    rows(100, 12, seed = 1).map(_.take(5)) should contain theSameElementsAs table.map(_.take(5))
  }

  test("the last column follows from the first three in most rows, not in all") {
    val table = rows(2000, 10, seed = 1)
    val usual = table.groupBy(_.take(3)).values.map(group => group.groupBy(_.last).values.map(_.size).max).sum
    usual should be > 1800
    usual should be < 2000
    table.map(_.last).distinct should have size 3
  }
}
