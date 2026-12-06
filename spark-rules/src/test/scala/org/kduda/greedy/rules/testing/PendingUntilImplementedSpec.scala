package org.kduda.greedy.rules.testing

import org.scalatest.exceptions.TestFailedException
import org.scalatest.exceptions.TestPendingException
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

class PendingUntilImplementedSpec extends AnyFlatSpec with Matchers with PendingUntilImplemented {

  "pendingUntilFixed" should "report a body that throws NotImplementedError as pending" in {
    a[TestPendingException] should be thrownBy pendingUntilFixed(throw new NotImplementedError("Phase 3"))
  }

  it should "report a body with a failing assertion as pending" in {
    a[TestPendingException] should be thrownBy pendingUntilFixed(1 shouldBe 2)
  }

  it should "fail once the body passes" in {
    a[TestFailedException] should be thrownBy pendingUntilFixed(1 shouldBe 1)
  }
}
