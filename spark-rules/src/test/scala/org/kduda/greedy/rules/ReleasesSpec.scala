package org.kduda.greedy.rules

import org.kduda.greedy.rules.Rounds.Releases
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import scala.concurrent.duration.DurationInt
import scala.concurrent.duration.FiniteDuration

class ReleasesSpec extends AnyFunSuite with Matchers {

  /** Releases with a clock that the test moves and collections that it counts. */
  private class Counted {
    private val time = new AtomicLong
    private val count = new AtomicInteger
    @volatile private var meeting = new CountDownLatch(0)
    val releases = new Releases(2.seconds, () => read(), () => count.incrementAndGet())

    private def read(): Long = {
      meeting.countDown()
      meeting.await()
      time.get
    }

    /** From now on the clock answers only when that many have asked it. */
    def waitFor(askers: Int): Unit = meeting = new CountDownLatch(askers)

    def pass(duration: FiniteDuration): Unit = time.addAndGet(duration.toNanos)
    def collections: Int = count.get
  }

  test("there is one collection in two seconds, however often rounds end") {
    val counted = new Counted
    Seq(1.second, 1.second, 1.second, 500.millis, 500.millis, 3.seconds).map { passed =>
      counted.pass(passed)
      counted.releases.ask()
      counted.releases.ask()
      counted.collections
    } shouldBe Seq(0, 1, 1, 1, 2, 3)
  }

  test("searches that ask at the same moment get one collection together") {
    val counted = new Counted
    counted.pass(5.seconds)
    counted.waitFor(2)
    val searches = Seq.fill(2)(new Thread(() => counted.releases.ask()))
    searches.foreach(_.start())
    searches.foreach(_.join())
    counted.collections shouldBe 1
  }
}
