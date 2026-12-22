package org.kduda.greedy.rules.golden

import org.kduda.greedy.testing.golden.GoldenCase

/** Which golden cases the new code is compared on, and which ones a run includes. */
object GoldenSelection {

  /** Cases whose golden says what the rules are: not rejected at upload, and not a legacy failure outside rule
    * induction (the empty file's `UnsupportedOperationException`).
    */
  def comparable(goldenCase: GoldenCase): Boolean =
    goldenCase.getRejected == null && goldenCase.getInput != "edge/empty-file"

  /** Cases whose input id matches system property `golden.include` (a regex, found anywhere), or every case. */
  def included(goldenCase: GoldenCase): Boolean =
    sys.props.get("golden.include").forall(_.r.findFirstIn(goldenCase.getInput).isDefined)
}
