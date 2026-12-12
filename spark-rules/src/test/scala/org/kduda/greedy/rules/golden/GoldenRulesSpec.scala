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
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import scala.jdk.CollectionConverters._

/** The golden corpus (`golden/`) against [[RuleInduction.induce]]: one test per manifest case, named by its id
  * (`<input> <mode> <heuristic>`). A case passes when its rules, in legacy rule lines, equal the case's golden `.rul`
  * file order-insensitively (`GoldenFiles.normalize`). Run by the Gradle task `golden` (`make golden`) only, on a
  * classic session; `test` and `integrationTest` exclude this package. The cases are induced [[Threads]] at a time,
  * started in `beforeAll`; each test awaits its own result.
  */
class GoldenRulesSpec extends AnyFunSuite with BeforeAndAfterAll {
  import GoldenRulesSpec._

  private val corpus = GoldenCorpus.Companion.fromSystemProperties()
  private val mcdTies = corpus.mcdTies().asScala
  private val cases = corpus.cases().asScala.toSeq.filter(GoldenSelection.included)
  private val pool = Executors.newFixedThreadPool(Threads)
  private var results = Map.empty[String, Future[Seq[String]]]

  cases.foreach(goldenCase => test(goldenCase.getId)(check(goldenCase)))

  override def beforeAll(): Unit =
    results = cases.filter(runs).map(c => c.getId -> pool.submit(() => induced(c))).toMap

  override def afterAll(): Unit = pool.shutdownNow()

  /** Cases legacy failed on, and inputs whose reading changes, are cancelled instead. */
  private def runs(goldenCase: GoldenCase): Boolean =
    goldenCase.getError == null && !GoldenSelection.KnownDifferences.contains(goldenCase.getInput)

  /** The rules of a case as normalized legacy rule lines. */
  private def induced(goldenCase: GoldenCase): Seq[String] = {
    val input = Tables.fromInput(InputTables.INSTANCE.read(corpus.input(goldenCase.getInput)))
    val rules =
      RuleInduction.induce(input, Mode.fromCode(goldenCase.getMode), Heuristic.fromCode(goldenCase.getHeuristic))
    normalize(LegacyRul.INSTANCE.render(Rules.toLegacy(rules).asJava))
  }

  private def check(goldenCase: GoldenCase): Unit = {
    Option(goldenCase.getError).foreach(error => cancel(s"legacy failed: $error"))
    GoldenSelection.KnownDifferences
      .get(goldenCase.getInput)
      .foreach(registry => cancel(s"registry #$registry changes how this input is read"))

    val actual =
      try results(goldenCase.getId).get()
      catch { case e: ExecutionException => throw e.getCause }
    val golden = Option(corpus.output(goldenCase, "rses")).getOrElse(fail("the manifest lists no .rul output"))
    val expected = normalize(Files.readString(golden))

    if (actual != expected) {
      fail(mismatch(expected, actual, mcdTies.contains(new InputMode(goldenCase.getInput, goldenCase.getMode))))
    }
  }
}

object GoldenRulesSpec {

  /** Cases induced at the same time; the `golden` task's session runs `local[4]`. */
  val Threads = 4

  private val ShownLines = 10

  private def normalize(rul: String): Seq[String] = GoldenFiles.INSTANCE.normalize("x.rul", rul).asScala.toSeq

  /** Up to [[ShownLines]] missing and extra lines (compared as multisets), and the MCD-tie note when it applies. */
  private[golden] def mismatch(expected: Seq[String], actual: Seq[String], mcdTie: Boolean): String = {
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
