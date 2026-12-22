package org.kduda.greedy.rules.golden

import org.kduda.greedy.testing.golden.GoldenCase
import org.kduda.greedy.testing.golden.GoldenCorpus

import scala.jdk.CollectionConverters._

/** Which golden cases the new code is compared on, and which ones a run includes. */
object GoldenSelection {

  /** Inputs whose goldens reflect legacy CSV reading (`GoldenCorpus.KNOWN_DIFFERENCES`), by registry number. Phase 4
    * updates their goldens and removes the entries.
    */
  val KnownDifferences: Map[String, Int] =
    GoldenCorpus.Companion.getKNOWN_DIFFERENCES.asScala.map { case (input, registry) =>
      input -> registry.intValue
    }.toMap

  /** Cases whose golden says what the rules are: not rejected at upload, not read differently by legacy, and not a
    * legacy failure outside rule induction (an `AnalysisException` on dotted column names, the empty file's
    * `UnsupportedOperationException`).
    */
  def comparable(goldenCase: GoldenCase): Boolean =
    goldenCase.getRejected == null && !KnownDifferences.contains(goldenCase.getInput) &&
      goldenCase.getInput != "edge/empty-file" && !Option(goldenCase.getError).exists(_.endsWith(".AnalysisException"))

  /** Cases whose input id matches system property `golden.include` (a regex, found anywhere), or every case. */
  def included(goldenCase: GoldenCase): Boolean =
    sys.props.get("golden.include").forall(_.r.findFirstIn(goldenCase.getInput).isDefined)
}
