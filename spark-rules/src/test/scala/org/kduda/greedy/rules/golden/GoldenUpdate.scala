package org.kduda.greedy.rules.golden

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.oracle.Oracle
import org.kduda.greedy.rules.oracle.Semantics
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.RuleRow
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.testing.golden.GoldenCase
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.GoldenFiles
import org.kduda.greedy.testing.golden.InputMode
import org.kduda.greedy.testing.golden.InputTables
import org.kduda.greedy.testing.golden.LegacyRul

import java.nio.file.Files
import scala.jdk.CollectionConverters._

/** Rewrites the golden outputs a registry change changes: `make golden-update R=<n> [DRY=1]`, args
  * `<registry> [--dry-run]`. For every comparable case it computes the rules under `Semantics.afterRegistry(n)` and
  * acts only where they differ from the golden `.rul`. Each change must be attributable to the registry change: for #2
  * the input-mode has an MCD tie (`mcd-ties.json`); for #10 and #12 the semantics before the change still reproduce the
  * golden. An unattributable change aborts the run before anything is written.
  */
object GoldenUpdate {

  /** The golden of a case, or what the oracle gives for it: rule lines (sorted), or the exception class. */
  private type Outcome = Either[String, Seq[String]]

  final case class Change(goldenCase: GoldenCase, before: Outcome, rules: Seq[RuleRow])

  def main(args: Array[String]): Unit = {
    val dryRun = args.contains("--dry-run")
    val registry = args.filterNot(_ == "--dry-run") match {
      case Array(number) if number.nonEmpty && number.forall(_.isDigit) => number.toInt
      case _ => throw new IllegalArgumentException("usage: GoldenUpdate <registry number> [--dry-run]")
    }
    val corpus = GoldenCorpus.Companion.fromSystemProperties()
    val changes = plan(corpus, registry)

    changes.foreach { change =>
      val after = lines(change.rules)
      val description = change.before match {
        case Left(error)   => s"$error -> ${after.size} lines"
        case Right(before) =>
          s"${before.size} -> ${after.size} lines (+${after.diff(before).size} -${before.diff(after).size})"
      }
      println(s"${change.goldenCase.getId}: $description")
    }
    println(s"registry #$registry changes ${changes.size} cases")
    changes.groupBy(c => (c.goldenCase.getMode, c.goldenCase.getHeuristic)).toSeq.sortBy(_._1).foreach {
      case ((mode, heuristic), cases) => println(s"  $mode $heuristic: ${cases.size}")
    }
    if (dryRun) println("dry run: nothing written")
    else changes.foreach(c => corpus.update(c.goldenCase, Rules.toLegacy(c.rules).asJava, registry))
  }

  /** The cases registry change `registry` changes, with their new rules.
    *
    * @throws IllegalArgumentException
    *   for a registry number without a semantics switch (only 2, 10 and 12 have one)
    * @throws IllegalStateException
    *   for a change that the registry change does not explain
    */
  def plan(corpus: GoldenCorpus, registry: Int): Seq[Change] = {
    val after = Semantics.afterRegistry(registry)
    val mcdTies = corpus.mcdTies().asScala
    corpus.cases().asScala.toSeq.filter(GoldenSelection.comparable).flatMap { goldenCase =>
      val table = InMemoryTable.fromInput(InputTables.INSTANCE.read(corpus.input(goldenCase.getInput)))
      val mode = Mode.fromCode(goldenCase.getMode)
      val heuristic = Heuristic.fromCode(goldenCase.getHeuristic)
      val golden: Outcome = Option(goldenCase.getError) match {
        case Some(error) => Left(error)
        case None        =>
          Right(
            GoldenFiles.INSTANCE.normalize("x.rul", Files.readString(corpus.output(goldenCase, "rses"))).asScala.toSeq
          )
      }
      def outcome(semantics: Semantics): Either[String, Seq[RuleRow]] =
        try Right(Oracle.induce(table, mode, heuristic, semantics))
        catch { case e: NoSuchElementException => Left(e.getClass.getName) }

      outcome(after) match {
        case result if result.map(lines) == golden => None
        case Left(error)                           =>
          throw new IllegalStateException(s"${goldenCase.getId}: fails with $error after registry #$registry")
        case Right(rules) =>
          val attributable = registry match {
            case 2 => mcdTies.contains(new InputMode(goldenCase.getInput, goldenCase.getMode))
            case _ => outcome(previous(registry)).map(lines) == golden
          }
          if (!attributable) {
            throw new IllegalStateException(
              s"${goldenCase.getId}: its rules change, but not because of registry #$registry; nothing was written"
            )
          }
          Some(Change(goldenCase, golden, rules))
      }
    }
  }

  private def previous(registry: Int): Semantics = registry match {
    case 10 => Semantics.afterRegistry(2)
    case 12 => Semantics.afterRegistry(10)
  }

  private def lines(rules: Seq[RuleRow]): Seq[String] = Rules.toLegacy(rules).map(LegacyRul.INSTANCE.renderLine).sorted
}
