package org.kduda.greedy.rules.benchmark

import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers
import org.xml.sax.InputSource

import java.io.StringReader
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

class BenchmarkReportSpec extends AnyFunSuite with Matchers {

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
    val files = BenchmarkReport.render(Seq(old, fresh))
    val charts = files.filter(_._1.endsWith(".svg"))
    charts should have size 9
    charts.foreach { case (name, svg) =>
      withClue(s"$name: ") {
        val root =
          DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(svg)))
        root.getDocumentElement.getTagName shouldBe "svg"
        svg should (include(">before<") and include(">after<"))
        files("engine.md") should include(s"($name)")
      }
    }
    val page = files("engine.md")
    page should include("| nursery dt m | 10 | 4 | -60 % |")
    page should include("| 1,000,000 rows | 200 | 50 | -75 % |")
    page should include("| `spark.executor.memory` | 2g | 1g |")
    page should not include "spark.master"
  }

  test("a case that only one series has gets a line of its own, and its number") {
    val page = BenchmarkReport.render(Seq(old, fresh))("engine.md")
    page should include("| 10 columns | 20 | – | – |")
    page should include("- 10 columns: not measured after")
  }

  test("a case that did not end is told, and has no number") {
    val stopped = measured("1000000 rows", "rows", 200)
      .copy(problem = Some("not done after 15 minutes"), seconds = Nil, rounds = Nil)
    val series = old.copy(cases = old.cases.filter(_.name != stopped.name) :+ stopped)
    val page = BenchmarkReport.render(Seq(series, fresh))("engine.md")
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
    val page = BenchmarkReport.render(Seq(old.copy(cases = cases), fresh))("engine.md")
    page should include("| 1,000,000 rows | 200 | 50 | -75 % | – | 2 | – |")
    page should include(s"- 1,000,000 rows, before: $cold")
    page should include("The run on 1,000 rows")
  }

  test("the report names every commit that was measured") {
    val again = old.cases.updated(0, old.cases.head.copy(commit = "fed4321 with changes", date = "2026-01-03"))
    BenchmarkReport.render(Seq(old.copy(cases = again)))("engine.md") should
      include("- **before**: commit `fed4321 with changes`, 2026-01-03; `abc1234`, 2026-01-02")
  }

  test("one series alone has no changes and no legend") {
    val files = BenchmarkReport.render(Seq(old))
    files("engine.md") should include("| nursery dt m | 10 |")
    files("engine.md") should not include "change"
    files("engine/files-time.svg") should not include ">before<"
  }

  test("series that cannot be compared give no report") {
    def refused(other: Measured) = the[IllegalArgumentException] thrownBy BenchmarkReport.render(Seq(old, other))
    def first(change: CaseMeasured => CaseMeasured) = fresh.copy(cases = fresh.cases.map(change))
    refused(fresh.copy(machine = Map("processors" -> "8"))).getMessage should include("was measured on")
    refused(first(_.copy(dataHash = "x"))).getMessage should include("have other data")
    refused(first(_.copy(rulesHash = "x"))).getMessage should include("found other rules")
  }

  test("the virtual machine may have a little more or less memory after another start, but not another size") {
    def having(memory: String) = fresh.copy(machine = Map("processors" -> "4", "memory" -> memory))
    BenchmarkReport.render(Seq(old, having("7999995904"))) should contain key "engine.md"
    the[IllegalArgumentException] thrownBy BenchmarkReport.render(Seq(old, having("6000000000"))) should
      have message "requirement failed: before was measured on " +
      s"${old.machine}, after on ${having("6000000000").machine}"
  }

  private val page = """# How the engine got faster
                       |<!-- numbers of the largest case -->
                       |old numbers
                       |<!-- end of numbers -->
                       |## One
                       |Told by hand.
                       |<!-- numbers of one -->
                       |<!-- end of numbers -->
                       |## Two
                       |<!-- numbers of two -->
                       |<!-- end of numbers -->
                       |The end.
                       |""".stripMargin

  private def step(label: String, seconds: Double) =
    label -> fresh.copy(label = label, cases = Seq(measured("1000000 rows", "rows", seconds)))

  test("each step is compared with the one before it, in charts and in the tables of a page written by hand") {
    val files = BenchmarkReport.renderSteps(old, Seq(step("one", 100), step("two", 50)), page)
    files.keySet shouldBe Set("optimizations.md") ++
      Seq("steps", "one", "two").flatMap(name => Seq(s"engine/$name-time.svg", s"engine/$name-memory.svg"))
    // in percent of the engine as it was: one goes from 100 to 50, two from there to 25
    files("engine/one-time.svg") should (include("without it: 100 %") and include("with it: 50 %"))
    files("engine/two-time.svg") should (include("without it: 50 %") and include("with it: 25 %"))
    val written = files("optimizations.md")
    written should (startWith("# How the engine got faster\n") and endWith("The end.\n") and include("Told by hand."))
    written should not include "old numbers"
    written should include("| 1,000,000 rows | 200 | 100 | -50 % |")
    written should include("| 1,000,000 rows | 100 | 50 | -50 % |")
    written should include("| before | 200 |")
    written should include("| two | 50 |")
  }

  test("a page written by hand keeps its text, and a step it does not tell of is refused") {
    val once = BenchmarkReport.renderSteps(old, Seq(step("one", 100), step("two", 50)), page)("optimizations.md")
    BenchmarkReport.renderSteps(old, Seq(step("one", 100), step("two", 50)), once)("optimizations.md") shouldBe once
    val refused = the[IllegalArgumentException] thrownBy BenchmarkReport.renderSteps(old, Seq(step("three", 1)), page)
    refused.getMessage should include("numbers of three")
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
