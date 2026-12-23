package org.kduda.greedy.rules.golden

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.oracle.Arithmetic
import org.kduda.greedy.rules.oracle.Oracle
import org.kduda.greedy.rules.oracle.Semantics
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.testing.golden.GoldenCase
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.InputTables
import org.kduda.greedy.testing.golden.LegacyRul
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import scala.jdk.CollectionConverters._

/** The reference implementation against the golden corpus: one test per comparable case. A case still holding legacy's
  * output passes when, for every decision attribute, some legacy MCD ranking (an order of the tied decisions, see
  * `Oracle.mcdTieClasses`) gives that attribute's golden `.rul` lines; a legacy failure passes when the oracle throws
  * the same exception. A case rewritten by a change to reading uploads (#11, #13, #14) passes when the oracle under
  * `Semantics.Target` gives its golden lines; one rewritten by #2, #10 or #12, under `Semantics.afterRegistry` of its
  * latest change. Run by `make golden` only.
  */
class OracleGoldenSpec extends AnyFunSuite with BeforeAndAfterAll {
  import OracleGoldenSpec._

  private val corpus = GoldenCorpus.Companion.fromSystemProperties()
  private val ranked = new AtomicInteger

  corpus
    .cases()
    .asScala
    .filter(c => GoldenSelection.comparable(c) && GoldenSelection.included(c))
    .foreach(goldenCase => test(goldenCase.getId)(check(goldenCase)))

  /** The case's golden `.rul` lines, sorted, per decision attribute. */
  private def goldenLines(goldenCase: GoldenCase): Map[String, Seq[String]] =
    LegacyRul.INSTANCE
      .parse(Files.readString(corpus.output(goldenCase, "rses")))
      .asScala
      .groupBy(_.getDecisionAttribute)
      .map { case (attribute, rules) => attribute -> rules.map(LegacyRul.INSTANCE.renderLine).sorted.toSeq }

  override def afterAll(): Unit =
    println(s"OracleGoldenSpec: ${ranked.get} cases needed an MCD ranking other than ascending")

  private def check(goldenCase: GoldenCase): Unit = {
    val table = InMemoryTable.fromInput(InputTables.INSTANCE.read(corpus.input(goldenCase.getInput)))
    val mode = Mode.fromCode(goldenCase.getMode)
    val heuristic = Heuristic.fromCode(goldenCase.getHeuristic)
    val registry = goldenCase.getRegistry.asScala.map(_.intValue).toSet
    val rewritten =
      if (registry.exists(ReadingChanges.contains)) Some(Semantics.Target)
      else registry.filter(Rewriting.contains).maxOption.map(Semantics.afterRegistry)
    val semantics = rewritten.getOrElse(Semantics.legacy(Map.empty))
    Option(goldenCase.getError) match {
      case Some(error) =>
        val thrown = intercept[Exception](Oracle.induce(table, mode, heuristic, semantics))
        assert(thrown.getClass.getName == error)
      case None if rewritten.isDefined =>
        val expected = goldenLines(goldenCase).values.flatten.toSeq.sorted
        val actual =
          Rules.toLegacy(Oracle.induce(table, mode, heuristic, semantics)).map(LegacyRul.INSTANCE.renderLine).sorted
        if (actual != expected) fail(GoldenRulesSpec.mismatch(expected, actual, mcdTie = false))
      case None =>
        val golden = goldenLines(goldenCase)
        val classes = Oracle.mcdTieClasses(table, mode)
        val attributes =
          (Oracle.prepare(table, mode, Semantics.legacy(Map.empty)).map(_.decisionAttribute) ++ golden.keys).distinct
        val needsRanking = attributes.map { attribute =>
          val expected = golden.getOrElse(attribute, Seq.empty)
          val orders = rankings(classes.getOrElse(attribute, Seq.empty))
          def lines(ranking: Seq[String]): Seq[String] = {
            // a table left with one decision has no rules
            val rules = Oracle
              .prepare(table, mode, Semantics.legacy(Map(attribute -> ranking)))
              .find(_.decisionAttribute == attribute)
              .map(Oracle.induceTable(_, heuristic, Arithmetic.Legacy))
              .getOrElse(Seq.empty)
            Rules.toLegacy(rules).map(LegacyRul.INSTANCE.renderLine).sorted
          }
          orders.indexWhere(lines(_) == expected) match {
            case -1 =>
              fail(
                s"$attribute: no legacy ranking of ${orders.size} reproduces the golden\n" +
                  GoldenRulesSpec.mismatch(expected, lines(orders.head), classes.contains(attribute))
              )
            case index => index > 0
          }
        }
        if (needsRanking.contains(true)) ranked.incrementAndGet()
        ()
    }
  }
}

object OracleGoldenSpec {

  /** Registry changes to the semantics whose goldens are compared under `Semantics.afterRegistry` of the latest. */
  val Rewriting: Set[Int] = Set(2, 10, 12)

  /** Registry changes to reading uploads: their goldens come from the rules under `Semantics.Target`. Entries 3, 5, 6
    * and 21 change no rule set and are ignored.
    */
  val ReadingChanges: Set[Int] = Set(11, 13, 14)

  /** Rankings tried per decision attribute before the case fails instead. */
  val MaxRankings = 5040

  /** Every ranking of the tie classes: a permutation of each class, concatenated; ascending first. */
  def rankings(classes: Seq[Seq[String]]): Seq[Seq[String]] = {
    val count = classes.map(c => (1 to c.size).map(BigInt(_)).product).product
    if (count > MaxRankings) {
      throw new IllegalStateException(
        s"$count MCD rankings of ${classes.map(_.mkString("{", ",", "}")).mkString} " +
          s"exceed $MaxRankings"
      )
    }
    classes.foldLeft(Seq(Seq.empty[String])) { (prefixes, c) =>
      for (prefix <- prefixes; order <- c.permutations.toSeq) yield prefix ++ order
    }
  }
}
