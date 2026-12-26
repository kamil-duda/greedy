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
import org.kduda.greedy.testing.golden.LegacyOutputs
import org.kduda.greedy.testing.golden.LegacyRul
import org.kduda.greedy.testing.golden.LegacyRule

import java.nio.file.Files
import scala.jdk.CollectionConverters._

/** Rewrites the golden outputs a registry change changes: `make golden-update R=<n> [DRY=1]`, args
  * `<registry> [--dry-run]`. For every comparable case it computes the rules under `Semantics.afterRegistry(n)` and
  * acts only where they differ from the golden `.rul`. Each change must be attributable to the registry change: for #2
  * the input-mode has an MCD tie (`mcd-ties.json`); for #10, #12 and #9 the semantics before the change still reproduce
  * the golden. An unattributable change aborts the run before anything is written.
  *
  * A change to reading uploads ([[ReadingChanges]]) concerns only its listed inputs, comparable or not: their cases get
  * the rules under `Semantics.Target` of the input as it is read now, or the upload problem that rejects it
  * ([[Rejections]]).
  *
  * Registry #3 and #6 change no rule, only how the rules are written: [[rewrite]] writes the rules of every golden
  * again, sorted for #3, and refuses to write unless each output holds the same lines as before (#3), or the same but
  * for the quotes around a csv cell (#6). Registry #7 gives the cases without rules the csv with metadata that legacy
  * failed to write ([[addMetadata]]).
  */
object GoldenUpdate {

  /** The golden of a case, or what the oracle gives for it: rule lines (sorted), or the exception class. */
  private type Outcome = Either[String, Seq[String]]

  /** A case's new golden: `after` holds its rules, or the code of the upload problem that rejects its input. */
  final case class Change(goldenCase: GoldenCase, before: Outcome, after: Either[String, Seq[RuleRow]])

  /** The registry change that orders the rules. */
  private val OrderChange = 3

  /** The registry change that quotes csv cells. */
  private val QuotingChange = 6

  /** The registry change that writes csv with metadata of no rules. */
  private val EmptyMetadataChange = 7

  /** Inputs each registry change to reading uploads reads differently. */
  val ReadingChanges: Map[Int, Set[String]] = Map(
    11 -> Set("edge/dotted-names", "edge/duplicate-names"),
    13 -> Set("edge/bom-crlf"),
    14 -> Set("edge/quoted-values"),
    15 -> Set("edge/empty-file", "edge/header-only"),
    21 -> Set.empty
  )

  /** Inputs rejected at upload, with the code of the problem. */
  val Rejections: Map[String, String] = Map(
    "edge/duplicate-names" -> "duplicate-column-names",
    "edge/empty-file" -> "empty-file",
    "edge/header-only" -> "header-only"
  )

  def main(args: Array[String]): Unit = {
    val dryRun = args.contains("--dry-run")
    val registry = args.filterNot(_ == "--dry-run") match {
      case Array(number) if number.nonEmpty && number.forall(_.isDigit) => number.toInt
      case _ => throw new IllegalArgumentException("usage: GoldenUpdate <registry number> [--dry-run]")
    }
    val corpus = GoldenCorpus.Companion.fromSystemProperties()
    registry match {
      case OrderChange | QuotingChange => rewrite(corpus, registry, dryRun)
      case EmptyMetadataChange         => addMetadata(corpus, dryRun)
      case _                           => update(corpus, registry, dryRun)
    }
  }

  private def update(corpus: GoldenCorpus, registry: Int, dryRun: Boolean): Unit = {
    val changes = plan(corpus, registry)

    changes.foreach { change =>
      val description = (change.before, change.after.map(lines)) match {
        case (Left(error), Left(code))     => s"$error -> rejected: $code"
        case (Right(before), Left(code))   => s"${before.size} lines -> rejected: $code"
        case (Left(error), Right(after))   => s"$error -> ${after.size} lines"
        case (Right(before), Right(after)) =>
          s"${before.size} -> ${after.size} lines (+${after.diff(before).size} -${before.diff(after).size})"
      }
      println(s"${change.goldenCase.getId}: $description")
    }
    println(s"registry #$registry changes ${changes.size} cases")
    changes.groupBy(c => (c.goldenCase.getMode, c.goldenCase.getHeuristic)).toSeq.sortBy(_._1).foreach {
      case ((mode, heuristic), cases) => println(s"  $mode $heuristic: ${cases.size}")
    }
    if (dryRun) println("dry run: nothing written")
    else
      changes.foreach { change =>
        change.after match {
          case Left(code)   => corpus.reject(change.goldenCase, code, registry)
          case Right(rules) =>
            val columns = InputTables.INSTANCE.read(corpus.input(change.goldenCase.getInput)).getColumns.asScala.toSeq
            corpus.update(change.goldenCase, Rules.toLegacy(rules).sorted(order(columns)).asJava, registry)
        }
      }
  }

  private def rewrite(corpus: GoldenCorpus, registry: Int, dryRun: Boolean): Unit = {
    val cases = corpus.cases().asScala.toSeq.filterNot(_.getOutputs.isEmpty)
    val changes = cases.flatMap { goldenCase =>
      val columns = InputTables.INSTANCE.read(corpus.input(goldenCase.getInput)).getColumns.asScala.toSeq
      val rules = LegacyRul.INSTANCE.parse(Files.readString(corpus.output(goldenCase, "rses"))).asScala.toSeq
      val written = (if (registry == OrderChange) rules.sorted(order(columns)) else rules).asJava
      val rewritten = goldenCase.getOutputs.asScala.toSeq.filter { case (format, fileName) =>
        val before = Files.readString(corpus.output(goldenCase, format))
        val after = format match {
          case "rses" => LegacyOutputs.INSTANCE.rses(written)
          case "csv"  => LegacyOutputs.INSTANCE.csv(written)
          case "csvm" => LegacyOutputs.INSTANCE.csvWithMetadata(written)
        }
        val same =
          if (registry == OrderChange)
            GoldenFiles.INSTANCE.normalize(fileName, after) == GoldenFiles.INSTANCE.normalize(fileName, before)
          else before == (if (format == "rses") after else unquoted(after))
        if (!same) {
          throw new IllegalStateException(
            s"${goldenCase.getId} $format: more than registry #$registry changes; nothing was written"
          )
        }
        after != before
      }
      if (rewritten.isEmpty) None else Some((goldenCase, written, rewritten.size))
    }
    println(s"registry #$registry rewrites ${changes.size} of ${cases.size} cases, ${changes.map(_._3).sum} files")
    changes.groupBy(_._1.getInput).toSeq.sortBy(_._1).filter(_ => registry == QuotingChange).foreach {
      case (input, cases) => println(s"  $input: ${cases.size}")
    }
    if (dryRun) println("dry run: nothing written")
    else changes.foreach { case (goldenCase, written, _) => corpus.update(goldenCase, written, registry) }
  }

  private def addMetadata(corpus: GoldenCorpus, dryRun: Boolean): Unit = {
    val cases = corpus.cases().asScala.toSeq.filter(c => !c.getOutputs.isEmpty && !c.getOutputs.containsKey("csvm"))
    cases.foreach { goldenCase =>
      if (Files.size(corpus.output(goldenCase, "rses")) > 0) {
        throw new IllegalStateException(s"${goldenCase.getId}: has rules but no csv with metadata; nothing was written")
      }
    }
    val inputModes = cases.map(c => (c.getInput, c.getMode)).distinct.size
    println(s"registry #$EmptyMetadataChange adds csv with metadata to ${cases.size} cases, in $inputModes input-modes")
    if (dryRun) println("dry run: nothing written")
    else cases.foreach(corpus.update(_, java.util.List.of[LegacyRule](), EmptyMetadataChange))
  }

  /** A csv output without the quotes of registry #6: the rule cell of each line as it was before the change. */
  private def unquoted(csv: String): String =
    csv
      .split("\n", -1)
      .map {
        case QuotedRule(index, rule, numbers) => s"$index,${rule.replace("\"\"", "\"")}$numbers"
        case line                             => line
      }
      .mkString("\n")

  private val QuotedRule = "(\\d+),\"(.*)\"((?:,\\d+)+)".r

  /** The order of downloaded rules: the decision attribute's position in the file, the decision, the positions of the
    * conditions' attributes, their values. Text compares by code point, a shorter list comes before one it begins.
    */
  private def order(columns: Seq[String]): Ordering[LegacyRule] = {
    import Ordering.Implicits._
    val position = columns.zipWithIndex.toMap
    // An empty value is printed as null
    def text(value: String): Seq[Int] = (if (value == "null") "" else value).codePoints().toArray.toSeq
    Ordering.by { rule =>
      val conditions = rule.getConditions.asScala.toSeq
      (
        position(rule.getDecisionAttribute),
        text(rule.getDecision),
        conditions.map(c => position(c.getAttribute)),
        conditions.map(c => text(c.getValue))
      )
    }
  }

  /** The cases registry change `registry` changes, with their new rules.
    *
    * @throws IllegalArgumentException
    *   for a registry number that is neither a reading change nor a semantics switch (`Semantics.RegistryChain`)
    * @throws IllegalStateException
    *   for a change that the registry change does not explain
    */
  def plan(corpus: GoldenCorpus, registry: Int): Seq[Change] =
    ReadingChanges.get(registry) match {
      case Some(inputs) => planReading(corpus, inputs)
      case None         => planSemantics(corpus, registry)
    }

  private def planReading(corpus: GoldenCorpus, inputs: Set[String]): Seq[Change] =
    corpus.cases().asScala.toSeq.filter(c => inputs.contains(c.getInput)).flatMap { goldenCase =>
      Rejections.get(goldenCase.getInput) match {
        case Some(code) if goldenCase.getRejected == code => None
        case Some(code) => Some(Change(goldenCase, golden(corpus, goldenCase), Left(code)))
        case None       =>
          val rules = Oracle.induce(
            InMemoryTable.fromInput(InputTables.INSTANCE.read(corpus.input(goldenCase.getInput))),
            Mode.fromCode(goldenCase.getMode),
            Heuristic.fromCode(goldenCase.getHeuristic),
            Semantics.Target
          )
          val before = golden(corpus, goldenCase)
          if (before == Right(lines(rules))) None else Some(Change(goldenCase, before, Right(rules)))
      }
    }

  private def golden(corpus: GoldenCorpus, goldenCase: GoldenCase): Outcome = Option(goldenCase.getError) match {
    case Some(error) => Left(error)
    case None        =>
      Right(GoldenFiles.INSTANCE.normalize("x.rul", Files.readString(corpus.output(goldenCase, "rses"))).asScala.toSeq)
  }

  private def planSemantics(corpus: GoldenCorpus, registry: Int): Seq[Change] = {
    val after = Semantics.afterRegistry(registry)
    val mcdTies = corpus.mcdTies().asScala
    corpus.cases().asScala.toSeq.filter(GoldenSelection.comparable).flatMap { goldenCase =>
      val table = InMemoryTable.fromInput(InputTables.INSTANCE.read(corpus.input(goldenCase.getInput)))
      val mode = Mode.fromCode(goldenCase.getMode)
      val heuristic = Heuristic.fromCode(goldenCase.getHeuristic)
      val before = golden(corpus, goldenCase)
      def outcome(semantics: Semantics): Either[String, Seq[RuleRow]] =
        try Right(Oracle.induce(table, mode, heuristic, semantics))
        catch { case e: NoSuchElementException => Left(e.getClass.getName) }

      outcome(after) match {
        case result if result.map(lines) == before => None
        case Left(error)                           =>
          throw new IllegalStateException(s"${goldenCase.getId}: fails with $error after registry #$registry")
        case Right(rules) =>
          val attributable = registry match {
            case 2 => mcdTies.contains(new InputMode(goldenCase.getInput, goldenCase.getMode))
            case _ => outcome(previous(registry)).map(lines) == before
          }
          if (!attributable) {
            throw new IllegalStateException(
              s"${goldenCase.getId}: its rules change, but not because of registry #$registry; nothing was written"
            )
          }
          Some(Change(goldenCase, before, Right(rules)))
      }
    }
  }

  private def previous(registry: Int): Semantics =
    Semantics.afterRegistry(Semantics.RegistryChain(Semantics.RegistryChain.indexOf(registry) - 1))

  private def lines(rules: Seq[RuleRow]): Seq[String] = Rules.toLegacy(rules).map(LegacyRul.INSTANCE.renderLine).sorted
}
