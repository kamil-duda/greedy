package org.kduda.greedy.rules.golden

import org.apache.spark.sql.DataFrame
import org.kduda.greedy.rules.DecisionTables
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.RoundListener
import org.kduda.greedy.rules.Rounds
import org.kduda.greedy.rules.RuleStatistics
import org.kduda.greedy.rules.StatisticsColumns
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.rules.testing.Tables
import org.kduda.greedy.rules.testing.TestSpark
import org.kduda.greedy.testing.golden.GoldenCase
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.GoldenFiles
import org.kduda.greedy.testing.golden.InputTables
import org.kduda.greedy.testing.golden.LegacyRul
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import scala.jdk.CollectionConverters._

/** The golden corpus (`golden/`) against the engine: one test per manifest case, named by its id (`<input> <mode>
  * <heuristic>`). A case passes when its rules, in legacy rule lines, equal the case's golden `.rul` file
  * order-insensitively (`GoldenFiles.normalize`). Run by the Gradle task `golden` (`make golden`) only, on a classic
  * session; `test` and `integrationTest` exclude this package.
  *
  * Each input is prepared once per mode ([[DecisionTables.prepare]]) and the five heuristics run on it
  * ([[Rounds.run]]), what [[org.kduda.greedy.rules.RuleInduction.induce]] does per case; [[Threads]] runs at a time,
  * started in `beforeAll`, and each test awaits its own result. The corpus's tables are tiny, so Spark's work per query
  * dominates: while this suite runs, the session uses one partition per stage and no adaptive execution
  * ([[CorpusSettings]]), which cuts that work by a third. The other suites keep Spark's defaults, adaptive execution
  * included.
  */
class GoldenRulesSpec extends AnyFunSuite with BeforeAndAfterAll {
  import GoldenRulesSpec._

  private val corpus = GoldenCorpus.Companion.fromSystemProperties()
  private val cases = corpus.cases().asScala.toSeq.filter(GoldenSelection.included)
  private val pool = Executors.newFixedThreadPool(Threads)
  private var results = Map.empty[String, Future[Induced]]
  private var previousSettings = Map.empty[String, Option[String]]

  cases.foreach(goldenCase => test(goldenCase.getId)(check(goldenCase)))

  override def beforeAll(): Unit = {
    val conf = TestSpark.session.conf
    previousSettings = CorpusSettings.map { case (key, _) => key -> conf.getOption(key) }.toMap
    CorpusSettings.foreach { case (key, value) => conf.set(key, value) }
    results = cases
      .filter(runs)
      .groupBy(c => (c.getInput, c.getMode))
      .toSeq
      .sortBy(_._1)
      .flatMap { case ((input, mode), group) =>
        val prepared = CompletableFuture.supplyAsync(() => prepare(input, Mode.fromCode(mode)), pool)
        group.map(c => c.getId -> prepared.thenApplyAsync(p => induced(p, Heuristic.fromCode(c.getHeuristic)), pool))
      }
      .toMap
  }

  override def afterAll(): Unit = {
    pool.shutdownNow()
    val conf = TestSpark.session.conf
    previousSettings.foreach {
      case (key, Some(value)) => conf.set(key, value)
      case (key, None)        => conf.unset(key)
    }
  }

  /** Cases legacy failed on, inputs rejected at upload, and inputs whose reading changes, are cancelled instead. */
  private def runs(goldenCase: GoldenCase): Boolean =
    goldenCase.getError == null && goldenCase.getRejected == null &&
      !GoldenSelection.KnownDifferences.contains(goldenCase.getInput)

  private def prepare(input: String, mode: Mode): DecisionTables.Prepared =
    DecisionTables.prepare(Tables.fromInput(InputTables.INSTANCE.read(corpus.input(input))), mode)

  /** The rules of a case as normalized legacy rule lines, and their statistics summed over decision attributes. */
  private def induced(prepared: DecisionTables.Prepared, heuristic: Heuristic): Induced = {
    val rules = Rounds.run(prepared, heuristic, RoundListener.Silent)
    Induced(normalize(LegacyRul.INSTANCE.render(Rules.toLegacy(rules).asJava)), statistics(rules))
  }

  private def check(goldenCase: GoldenCase): Unit = {
    Option(goldenCase.getError).foreach(error => cancel(s"legacy failed: $error"))
    Option(goldenCase.getRejected).foreach(code => cancel(s"rejected at upload: $code"))
    GoldenSelection.KnownDifferences
      .get(goldenCase.getInput)
      .foreach(registry => cancel(s"registry #$registry changes how this input is read"))

    val actual =
      try results(goldenCase.getId).get()
      catch { case e: ExecutionException => throw e.getCause }
    val golden = Option(corpus.output(goldenCase, "rses")).getOrElse(fail("the manifest lists no .rul output"))
    val expected = normalize(Files.readString(golden))

    if (actual.lines != expected) {
      fail(mismatch(expected, actual.lines, mcdTie = false))
    }
    // csv with metadata ends with the coverage and length blocks: name, "min,avg,max", values
    Option(corpus.output(goldenCase, "csvm")).foreach { csvm =>
      val printed = Files.readString(csvm).split("\n").toSeq.takeRight(6)
      val computed = Seq("coverage", "min,avg,max", actual.coverage, "length", "min,avg,max", actual.length)
      if (computed != printed)
        fail(s"statistics differ: ${computed.mkString(" | ")} against ${printed.mkString(" | ")}")
    }
  }
}

object GoldenRulesSpec {

  /** A case's rule lines and its statistics as legacy printed them: `min,avg,max` for coverage and for length. */
  final case class Induced(lines: Seq[String], coverage: String, length: String)

  private object Induced {
    def apply(lines: Seq[String], statistics: (String, String)): Induced = Induced(lines, statistics._1, statistics._2)
  }

  /** `RuleStatistics.summarize` summed over decision attributes, printed as legacy did (averages as Float). */
  private def statistics(rules: DataFrame): (String, String) = {
    val rows = RuleStatistics.summarize(rules).collect().toSeq
    def line(minimum: String, maximum: String, total: String): String = {
      val count = rows.map(_.getAs[Long](StatisticsColumns.Rules)).sum
      if (count == 0) ""
      else {
        val sum = rows.map(_.getAs[Long](total)).sum
        s"${rows.map(_.getAs[Long](minimum)).min},${sum.toFloat / count.toFloat},${rows.map(_.getAs[Long](maximum)).max}"
      }
    }
    (
      line(StatisticsColumns.CoverageMin, StatisticsColumns.CoverageMax, StatisticsColumns.CoverageSum),
      line(StatisticsColumns.LengthMin, StatisticsColumns.LengthMax, StatisticsColumns.LengthSum)
    )
  }

  /** Runs at a time: system property `greedy.golden.threads`, which the `golden` task also gives the session as
    * `local[n]`.
    */
  val Threads: Int = sys.props.get("greedy.golden.threads").map(_.toInt).getOrElse(8)

  /** The session's settings while the suite runs: one partition per stage, no adaptive execution. On the corpus's tiny
    * tables this does a third less work than Spark's defaults; adaptive execution off without one partition does more.
    */
  val CorpusSettings: Seq[(String, String)] = Seq(
    "spark.sql.adaptive.enabled" -> "false",
    "spark.sql.shuffle.partitions" -> "1",
    "spark.sql.leafNodeDefaultParallelism" -> "1"
  )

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
