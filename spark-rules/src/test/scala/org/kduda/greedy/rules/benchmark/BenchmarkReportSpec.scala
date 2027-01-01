package org.kduda.greedy.rules.benchmark

import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import org.xml.sax.InputSource

import java.io.StringReader
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

class BenchmarkReportSpec extends AnyFunSuite with Matchers {
  private val Page = "engine-optimizations.md"

  private def measured(name: String, group: String, seconds: Double, heap: Double = 50e6): CaseMeasured = {
    val rounds = Seq(1.0, 2.0).map(n => RoundMeasured(30, 60, PerProcess(100e6, n * heap), n * 1e6))
    CaseMeasured(
      name,
      group,
      1000,
      10,
      "abc1234",
      "2026-01-02",
      None,
      None,
      "data",
      7,
      "rules",
      Seq(seconds + 1, seconds, seconds - 1),
      Seq(2, 3),
      PerProcess(4, 5),
      PerProcess(400e6, 600e6),
      PerProcess(0.5, 0.25),
      rounds,
      8e6,
      0,
      3e6
    )
  }

  private val old: Measured = Measured(
    "before",
    Map("processors" -> "4", "memory" -> "8000000000"),
    Map("spark.executor.memory" -> "2g", "spark.master" -> "m"),
    Seq(
      measured("nursery dt m", "files", 10),
      measured("1000 rows", "rows", 5),
      measured("1000000 rows", "rows", 200),
      measured("10 columns", "columns", 20)
    )
  )

  private val fresh: Measured = old.copy(
    label = "after",
    settings = Map("spark.executor.memory" -> "1g", "spark.master" -> "m"),
    cases = Seq(
      measured("nursery dt m", "files", 4),
      measured("1000 rows", "rows", 5),
      measured("1000000 rows", "rows", 50, heap = 25e6)
    ).map(_.copy(commit = "def5678"))
  )

  /** A page that shows every chart and has a place for every table, those of `steps` included. */
  private def page(steps: Seq[String]): String = {
    val ofEnds = Seq("files", "rows", "columns").flatMap(of => Seq(s"$of-time", s"$of-memory")) ++
      Seq("rounds-executor", "rounds-driver", "rounds-kept")
    val charts = ofEnds ++ ("steps" +: steps).flatMap(name => Seq(s"$name-time", s"$name-memory"))
    val tables = Seq("the series", "files", "rows", "columns", "the rounds", "the largest case") ++ steps
    val places = tables.map(of => s"<!-- numbers of $of -->\nold numbers\n<!-- end of numbers -->")
    (("# Told by hand" +: charts.map(name => s"![$name](engine/$name.svg)")) ++ places :+ "The end.\n").mkString("\n")
  }

  private def rendered(ends: Seq[Measured], on: String = onlyEnds): Map[String, String] =
    BenchmarkReport.render(ends, Nil, on)

  /** Without the places for steps, whose old numbers would stay. */
  private def onlyEnds: String =
    page(Nil).replace("<!-- numbers of the largest case -->\nold numbers\n<!-- end of numbers -->\n", "")

  test("the numbers of a series come back from its file as they were") {
    val file = Files.createTempDirectory("benchmark").resolve("engine/before.json")
    val stopped =
      old.cases.head.copy(
        name = "x",
        problem = Some("not done after 15 minutes"),
        note = Some("n"),
        seconds = Nil,
        rounds = Nil
      )
    val all = old.copy(cases = old.cases :+ stopped)
    Measured.write(all, file)
    Measured.read(file) shouldBe all
  }

  test("a report of two series has both in every chart, and the change in percent in the tables") {
    val files = rendered(Seq(old, fresh))
    val charts = files.filter(_._1.endsWith(".svg"))
    charts should have size 9
    charts.foreach { case (name, svg) =>
      withClue(s"$name: ") {
        val root =
          DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(svg)))
        root.getDocumentElement.getTagName shouldBe "svg"
        svg should (include(">before<") and include(">after<"))
      }
    }
    val page = files(Page)
    page should include("| nursery dt m | 10 | 4 | -60 % |")
    page should include("| 1,000,000 rows | 200 | 50 | -75 % |")
    page should include("| `spark.executor.memory` | 2g | 1g |")
    page should not include "spark.master"
  }

  test("a case that only one series has gets a line of its own, and its number") {
    val page = rendered(Seq(old, fresh))(Page)
    page should include("| 10 columns | 20 | – | – |")
    page should include("- 10 columns: not measured after")
  }

  test("a case that did not end is told, and has no number") {
    val stopped = measured("1000000 rows", "rows", 200)
      .copy(problem = Some("not done after 15 minutes"), seconds = Nil, rounds = Nil)
    val series = old.copy(cases = old.cases.filter(_.name != stopped.name) :+ stopped)
    val page = rendered(Seq(series, fresh))(Page)
    page should include("| 1,000,000 rows | – | 50 | – |")
    page should include("- 1,000,000 rows, before: not done after 15 minutes")
    // the largest run that both have is shown round by round
    page should include("The run on 1,000 rows")
  }

  test("what is different about a case is told, and numbers it lacks are left out") {
    val cold = "measured once, by the first run after the start"
    val cases = old.cases.map {
      case one if one.name == "1000000 rows" => one.copy(note = Some(cold), seconds = Seq(200), rounds = Nil)
      case one                               => one
    }
    val page = rendered(Seq(old.copy(cases = cases), fresh))(Page)
    page should include("| 1,000,000 rows | 200 | 50 | -75 % | – | 2 | – |")
    page should include(s"- 1,000,000 rows, before: $cold")
    page should include("The run on 1,000 rows")
  }

  test("the report names every commit that was measured") {
    val again = old.cases.updated(0, old.cases.head.copy(commit = "fed4321 with changes", date = "2026-01-03"))
    rendered(Seq(old.copy(cases = again)))(Page) should
      include("- **before**: commit `fed4321 with changes`, 2026-01-03; `abc1234`, 2026-01-02")
  }

  test("one series alone has no changes and no legend") {
    val files = rendered(Seq(old))
    files(Page) should include("| nursery dt m | 10 |")
    files(Page) should not include "change"
    files("engine/files-time.svg") should not include ">before<"
  }

  test("series that cannot be compared give no report") {
    def refused(other: Measured) = the[IllegalArgumentException] thrownBy rendered(Seq(old, other))
    def first(change: CaseMeasured => CaseMeasured) = fresh.copy(cases = fresh.cases.map(change))
    refused(fresh.copy(machine = Map("processors" -> "8"))).getMessage should include("was measured on")
    refused(first(_.copy(dataHash = "x"))).getMessage should include("have other data")
    refused(first(_.copy(rulesHash = "x"))).getMessage should include("found other rules")
  }

  test("the virtual machine may have a little more or less memory after another start, but not another size") {
    def having(memory: String) = fresh.copy(machine = Map("processors" -> "4", "memory" -> memory))
    rendered(Seq(old, having("7999995904"))) should contain key Page
    the[IllegalArgumentException] thrownBy rendered(Seq(old, having("6000000000"))) should
      have message "requirement failed: before was measured on " +
      s"${old.machine}, after on ${having("6000000000").machine}"
  }

  private def step(label: String, seconds: Double) =
    label -> fresh.copy(label = label, cases = Seq(measured("1000000 rows", "rows", seconds)))

  private val two = Seq(step("one", 100), step("two", 50))

  test("each step is compared with the one before it, in charts and in tables") {
    val files = BenchmarkReport.render(Seq(old, fresh), two, page(Seq("one", "two")))
    files.keySet -- rendered(Seq(old, fresh)).keySet shouldBe
      Seq("steps", "one", "two").flatMap(name => Seq(s"engine/$name-time.svg", s"engine/$name-memory.svg")).toSet
    // in percent of the engine as it was: one goes from 100 to 50, two from there to 25
    files("engine/one-time.svg") should (include("without it: 100 %") and include("with it: 50 %"))
    files("engine/two-time.svg") should (include("without it: 50 %") and include("with it: 25 %"))
    val written = files(Page)
    written should include("| 1,000,000 rows | 200 | 100 | -50 % |")
    written should include("| 1,000,000 rows | 100 | 50 | -50 % |")
    written should include("| before | 200 |")
    written should include("| two | 50 |")
  }

  test("only what is between the marks is written anew, and the rest of the page stays") {
    val written = rendered(Seq(old, fresh))(Page)
    written should (startWith("# Told by hand\n") and endWith("The end.\n") and not include "old numbers")
    rendered(Seq(old, fresh), written)(Page) shouldBe written
  }

  test("a page without a place for a table or a chart is refused") {
    def refused(steps: Seq[(String, Measured)], page: String) =
      (the[IllegalArgumentException] thrownBy BenchmarkReport.render(Seq(old, fresh), steps, page)).getMessage
    refused(two, page(Seq("one"))) should include("numbers of two")
    refused(Nil, page(Nil).replace("(engine/rows-time.svg)", "")) should include("does not show engine/rows-time.svg")
  }

  test("axes end at a round number past the largest value") {
    Charts.steps(10) shouldBe Seq(0, 5, 10)
    Charts.steps(41) shouldBe Seq(0, 20, 40, 60)
    Charts.steps(0.9) shouldBe Seq(0, 0.5, 1)
    Charts.decades(5, 200) shouldBe Seq(1, 10, 100, 1000)
    Charts.decades(3, 4) shouldBe Seq(1, 10)
    Seq(0, 0.04, 3.14159, 9.96, 1234567).map(Charts.number(_)) shouldBe Seq("0", "0", "3.1", "10", "1,234,567")
  }
}
