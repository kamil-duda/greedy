package org.kduda.greedy.rules.testing

import org.scalatest.concurrent.ThreadSignaler
import org.scalatest.concurrent.TimeLimits
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.util.concurrent.TimeoutException
import scala.concurrent.duration._

class PollingSpec extends AnyFunSuite with Matchers with TimeLimits {

  private def reads[A](values: A*): () => A = {
    val it = values.iterator
    () => if (it.hasNext) it.next() else values.last
  }

  test("returns the value once two reads in a row agree") {
    Polling.settle(1.millis, 1.minute)(reads(1, 2, 3, 3))(_ => true) shouldBe 3
  }

  test("keeps reading while the value is not settled, even when reads agree") {
    Polling.settle(1.millis, 1.minute)(reads("running", "running", "done", "done"))(_ == "done") shouldBe "done"
  }

  test("fails after the deadline when the value never settles, naming the last value") {
    val failure = failAfter(5.seconds) {
      the[TimeoutException] thrownBy Polling.settle(10.millis, 300.millis)(reads("running"))(_ == "done")
    }(ThreadSignaler, implicitly)
    failure.getMessage should include("running")
  }
}
