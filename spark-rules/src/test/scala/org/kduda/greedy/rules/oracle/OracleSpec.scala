package org.kduda.greedy.rules.oracle

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.InMemoryTable.literal
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.InputMode
import org.kduda.greedy.testing.golden.InputTables
import org.scalatest.LoneElement
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.nio.file.Files
import scala.jdk.CollectionConverters._

/** The semantics switches of the reference implementation; the behaviours it shares with the engine are in
  * `OracleBehavioursSpec`.
  */
class OracleSpec extends AnyFunSuite with Matchers with LoneElement {

  /** The decision group `A=0` ends up with under registry #2. */
  private def mcdWinner(table: InMemoryTable): Seq[String] =
    Oracle.prepare(table, Mode.DECISION_TABLE, Semantics.afterRegistry(2)).flatMap(_.rows).collect {
      case (Vector("0"), decision) => decision
    }

  test("registry #2: an MCD tie goes to the smallest decision in Spark's string order (Review Focus 5)") {
    // "10" < "9" as strings
    mcdWinner(literal("A,D", "0,9", "0,10", "1,9", "2,10")) shouldBe Seq("10")
    // code-point order: Z < a < ą < U+FFFF < 😀
    mcdWinner(literal("A,D", "0,Z", "0,a", "0,ą", "0,\uFFFF", "0,😀", "1,x")) shouldBe Seq("Z")
    // UTF-8 bytes, not UTF-16 units: Java's compareTo would put 😀 (a surrogate pair) before U+FFFF
    mcdWinner(literal("A,D", "0,\uFFFF", "0,😀", "1,x")) shouldBe Seq("\uFFFF")
  }

  private val everySemantics = Seq(
    Semantics.Target,
    Semantics.legacy(Map.empty),
    Semantics.LegacyWithAscendingTies,
    Semantics.afterRegistry(10),
    Semantics.afterRegistry(12)
  )

  private def rules(table: InMemoryTable, semantics: Semantics, heuristic: Heuristic = Heuristic.M): Seq[String] =
    Rules.render(Oracle.induce(table, Mode.DECISION_TABLE, heuristic, semantics))

  test("the semantics presets follow the registry chain #2, #10, #12, #9") {
    Semantics.afterRegistry(2) shouldBe Semantics.LegacyWithAscendingTies
    Semantics.afterRegistry(10) shouldBe
      Semantics(
        Arithmetic.Legacy,
        McdTies.ValueAscending,
        EmptyConditionsInMcd.Resolved,
        MissingValuesReading.Legacy
      )
    Semantics.afterRegistry(12) shouldBe Semantics.Target.copy(missingValues = MissingValuesReading.Legacy)
    Semantics.afterRegistry(9) shouldBe Semantics.Target
    Semantics.Target shouldBe
      Semantics(
        Arithmetic.Exact,
        McdTies.ValueAscending,
        EmptyConditionsInMcd.Resolved,
        MissingValuesReading.OneValue
      )
    Semantics.legacy(Map("D" -> Seq("y"))) shouldBe
      Semantics(
        Arithmetic.Legacy,
        McdTies.Ranked(Map("D" -> Seq("y"))),
        EmptyConditionsInMcd.Legacy,
        MissingValuesReading.Legacy
      )
    Semantics.RegistryChain.map(Semantics.afterRegistry) should have size 4
    an[IllegalArgumentException] should be thrownBy Semantics.afterRegistry(1)
  }

  test("an MCD tie follows the given ranking, or the smallest value") {
    val tied = literal("A,D", "0,y", "0,n", "1,y", "2,n")

    rules(tied, Semantics.legacy(Map("D" -> Seq("y", "n")))) shouldBe
      Seq("A=0 => D=y [1]", "A=1 => D=y [1]", "A=2 => D=n [1]")
    rules(tied, Semantics.legacy(Map("D" -> Seq("n", "y")))) shouldBe
      Seq("A=0 => D=n [1]", "A=1 => D=y [1]", "A=2 => D=n [1]")
    rules(tied, Semantics.LegacyWithAscendingTies) shouldBe Seq("A=0 => D=n [1]", "A=1 => D=y [1]", "A=2 => D=n [1]")
  }

  test("a ranking only orders decisions with equal counts") {
    // n=2 beats y=1 whatever the ranking says
    rules(literal("A,D", "0,y", "0,n", "1,n"), Semantics.legacy(Map("D" -> Seq("y", "n")))) shouldBe empty
  }

  test("ascending ties compare by code point, not by UTF-16 unit") {
    // U+FF5E is one UTF-16 unit above the surrogates of U+1F600, but below its code point
    val tied = literal("A,D", "0,～", "0,😀", "1,～", "2,😀")
    rules(tied, Semantics.Target) should contain("A=0 => D=～ [1]")
  }

  test("under legacy semantics, an empty condition in an inconsistent group makes every heuristic fail") {
    Heuristic.values.foreach { heuristic =>
      withClue(s"$heuristic: ") {
        a[NoSuchElementException] should be thrownBy
          rules(literal("A,D", ",y", ",n", "1,n"), Semantics.LegacyWithAscendingTies, heuristic)
      }
    }
  }

  test("an empty decision never wins an inconsistent group, under every semantics") {
    // decision counts: "" = 3, y = 1, n = 1
    val table = literal("A,B,D", "0,0,y", "0,0,", "1,1,", "2,2,", "3,3,n")
    everySemantics.foreach { semantics =>
      withClue(s"$semantics: ") {
        val prepared = Oracle.prepare(table, Mode.DECISION_TABLE, semantics).loneElement
        prepared.rows.filter(_._1 == Vector("0", "0")) shouldBe Vector(Vector("0", "0") -> "y")
      }
    }
  }

  test("before registry #9 the words are texts and an empty decision decides") {
    rules(literal("A,D", "?,y", ",n", "NULL,"), Semantics.afterRegistry(12)) shouldBe
      Seq("A=? => D=y [1]", "A=NULL => D=null [1]", "A=null => D=n [1]")
  }

  test("tables without a second decision yield no rules") {
    Seq(literal("D", "y", "n"), literal("A,D", "1,y"), literal("A,D", "1,y", "1,y"), literal("A,D")).foreach { table =>
      withClue(s"$table: ") {
        Oracle.prepare(table, Mode.DECISION_TABLE, Semantics.Target) shouldBe empty
        rules(table, Semantics.Target) shouldBe empty
      }
    }
  }

  test("a table without columns yields no rules in either mode") {
    Mode.values.foreach(mode =>
      Oracle.induce(InMemoryTable(Vector.empty, Vector.empty), mode, Heuristic.M, Semantics.Target) shouldBe empty
    )
  }

  test("an information system gives one prepared table per column, that column last, the others in input order") {
    val prepared = Oracle.prepare(literal("B,A,C", "0,0,x", "1,1,y"), Mode.INFORMATION_SYSTEM, Semantics.Target)
    prepared.map(p => (p.decisionAttribute, p.conditionAttributes)) shouldBe
      Vector("B" -> Vector("A", "C"), "A" -> Vector("B", "C"), "C" -> Vector("B", "A"))
    prepared.head.rows.toSet shouldBe Set(Vector("0", "x") -> "0", Vector("1", "y") -> "1")
  }

  test("duplicate rows count once") {
    // y appears in 1 distinct row, n in 2: with duplicates y would win the group
    val prepared =
      Oracle.prepare(literal("A,D", "0,y", "0,n", "1,y", "1,y", "1,y", "2,n"), Mode.DECISION_TABLE, Semantics.Target)
    prepared.loneElement.rows.toSet shouldBe Set(Vector("0") -> "n", Vector("1") -> "y", Vector("2") -> "n")
  }

  test("RM keeps a condition that does not narrow the table, under both arithmetics (Review Focus 4)") {
    // confirmed against the legacy code on 2026-12-12 with a scratch characterization test
    val table = literal("A,B,C,D", "k,0,0,y", "k,0,1,n", "k,1,0,n", "k,1,1,y", "k,2,2,y")
    Seq(Semantics.Target, Semantics.LegacyWithAscendingTies).foreach { semantics =>
      rules(table, semantics, Heuristic.RM) shouldBe Seq(
        "A=k & B=0 & C=0 => D=y [1]",
        "A=k & B=1 & C=1 => D=y [1]",
        "B=0 & C=1 => D=n [1]",
        "B=1 & C=0 => D=n [1]",
        "B=2 => D=y [1]"
      )
    }
  }

  test("mcdTieClasses groups the tied decisions whose order decides a merged group") {
    // groups (0) and (1) tie y/n and x/w at count 2; z is in no group; the group with an empty condition is skipped
    val table =
      literal("A,D", "0,y", "0,n", "1,x", "1,w", "2,y", "3,n", "5,x", "6,w", "7,z", "8,z", ",a", ",b", "9,a", "10,b")
    Oracle.mcdTieClasses(table, Mode.DECISION_TABLE) shouldBe Map("D" -> Seq(Seq("n", "y"), Seq("w", "x")))
    Oracle.mcdTieClasses(literal("A,D", "0,y", "0,n", "1,n"), Mode.DECISION_TABLE) shouldBe empty
  }

  test("mcdTieClasses joins tie sets that share a decision") {
    // groups tie {a, b} and {b, c}: one ranking must order all three
    val table = literal("A,D", "0,a", "0,b", "1,b", "1,c", "2,a", "3,c")
    Oracle.mcdTieClasses(table, Mode.DECISION_TABLE) shouldBe Map("D" -> Seq(Seq("a", "b", "c")))
  }

  test("induceTable gives the rules of one prepared table") {
    val table = literal("B,A,C", "0,0,x", "1,1,y")
    val prepared = Oracle.prepare(table, Mode.INFORMATION_SYSTEM, Semantics.Target)
    prepared.flatMap(Oracle.induceTable(_, Heuristic.M, Arithmetic.Exact)) shouldBe
      Oracle.induce(table, Mode.INFORMATION_SYSTEM, Heuristic.M, Semantics.Target)
  }

  test("hasMcdTie finds exactly the input-modes of mcd-ties.json") {
    val corpus = GoldenCorpus.Companion.fromSystemProperties()
    val expected = corpus.mcdTies().asScala.toSet
    // edge/empty-file has no header to read and no tables
    val inputs =
      corpus.cases().asScala.map(c => c.getInput).distinct.filterNot(i => Files.readString(corpus.input(i)).isBlank)
    val found = for {
      input <- inputs
      table = InMemoryTable.fromInput(InputTables.INSTANCE.read(corpus.input(input)))
      mode <- Mode.values.toSeq
      if Oracle.hasMcdTie(table, mode)
    } yield new InputMode(input, mode.code)

    found.toSet shouldBe expected
    expected should contain(new InputMode("edge/mcd-tie", "dt"))
    // paper-sample has a tie only in mode is
    expected should not contain new InputMode("fixtures/paper-sample", "dt")
  }
}
