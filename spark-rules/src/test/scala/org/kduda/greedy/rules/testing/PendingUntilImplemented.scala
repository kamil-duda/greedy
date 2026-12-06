package org.kduda.greedy.rules.testing

import org.scalactic.source
import org.scalatest.Assertion
import org.scalatest.Assertions
import org.scalatest.PendingStatement

/** ScalaTest's `pendingUntilFixed` that also counts `NotImplementedError` as still failing.
  *
  * ScalaTest reports a body as pending only when it throws an `Exception` or an `AssertionError`. The engine stubs
  * throw `NotImplementedError`, an `Error`, which would fail the test instead (the Kotlin `@Pending` treats every
  * throwable as pending). A body that passes still fails the test, so the marker goes in the change that makes it pass.
  * Mixed into the specs whose tests wait for Phase 3; remove it once none of them calls `pendingUntilFixed`.
  */
trait PendingUntilImplemented extends Assertions {

  override def pendingUntilFixed(f: => Unit)(implicit pos: source.Position): Assertion with PendingStatement =
    super.pendingUntilFixed {
      try f
      catch { case e: NotImplementedError => throw new UnsupportedOperationException(e.getMessage, e) }
    }
}
