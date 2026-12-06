package org.kduda.greedy.rules.golden

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.RuleInduction
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.rules.testing.Tables
import org.kduda.greedy.testing.golden.GoldenCase
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.GoldenFiles
import org.kduda.greedy.testing.golden.InputMode
import org.kduda.greedy.testing.golden.InputTables
import org.kduda.greedy.testing.golden.LegacyRul
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import scala.jdk.CollectionConverters._

/** The golden corpus (`golden/`) against [[RuleInduction.induce]]: one test per manifest case, named by its id
  * (`<input> <mode> <heuristic>`). A case passes when its rules, in legacy rule lines, equal the case's golden `.rul`
  * file order-insensitively (`GoldenFiles.normalize`). Run by the Gradle task `golden` (`make golden`) only, on a
  * classic session; `test` and `integrationTest` exclude this package.
  */
class GoldenRulesSpec extends AnyFunSuite {
  import GoldenRulesSpec._

  private val corpus = GoldenCorpus.Companion.fromSystemProperties()
  private val mcdTies = corpus.mcdTies().asScala

  corpus.cases().asScala.foreach(goldenCase => test(goldenCase.getId)(check(goldenCase)))

  private def check(goldenCase: GoldenCase): Unit = {
    Option(goldenCase.getError).foreach(error => cancel(s"legacy failed: $error"))
    KnownDifferences
      .get(goldenCase.getInput)
      .foreach(registry => cancel(s"registry #$registry changes how this input is read"))

    val input = Tables.fromInput(InputTables.INSTANCE.read(corpus.input(goldenCase.getInput)))
    val rules =
      RuleInduction.induce(input, Mode.fromCode(goldenCase.getMode), Heuristic.fromCode(goldenCase.getHeuristic))
    val actual = normalize(LegacyRul.INSTANCE.render(Rules.toLegacy(rules).asJava))
    val golden = Option(corpus.output(goldenCase, "rses")).getOrElse(fail("the manifest lists no .rul output"))
    val expected = normalize(Files.readString(golden))

    if (actual != expected) {
      fail(mismatch(expected, actual, mcdTies.contains(new InputMode(goldenCase.getInput, goldenCase.getMode))))
    }
  }
}

object GoldenRulesSpec {

  /** Inputs whose goldens reflect legacy CSV reading, which the new upload path replaces, by registry number. Phase 4
    * updates their goldens and removes the entries.
    */
  val KnownDifferences: Map[String, Int] =
    Map("edge/bom-crlf" -> 13, "edge/quoted-values" -> 14, "edge/duplicate-names" -> 11)

  private val ShownLines = 10

  private def normalize(rul: String): Seq[String] = GoldenFiles.INSTANCE.normalize("x.rul", rul).asScala.toSeq

  /** Up to [[ShownLines]] missing and extra lines (compared as multisets), and the MCD-tie note when it applies. */
  private def mismatch(expected: Seq[String], actual: Seq[String], mcdTie: Boolean): String = {
    def listed(label: String, lines: Seq[String]): Seq[String] =
      if (lines.isEmpty) Seq.empty
      else {
        val more = lines.size - ShownLines
        Seq(s"$label (${lines.size}):") ++ lines.take(ShownLines).map("  " + _) ++
          (if (more > 0) Seq(s"  ... $more more") else Seq.empty)
      }
    val header = s"rules differ from the golden .rul (${expected.size} expected, ${actual.size} actual lines)"
    val tie = if (mcdTie) Seq("MCD tie in this input-mode (registry #2)") else Seq.empty
    (Seq(header) ++ listed("missing", expected.diff(actual)) ++ listed("extra", actual.diff(expected)) ++ tie)
      .mkString("\n")
  }
}
