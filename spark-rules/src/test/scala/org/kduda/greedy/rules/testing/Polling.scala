package org.kduda.greedy.rules.testing

import java.util.concurrent.TimeoutException
import scala.concurrent.duration.FiniteDuration

/** Waits for a value read from outside, such as a REST API, to stop changing. */
object Polling {

  /** Reads every `interval` until two reads in a row agree and `settled` holds for the value; fails once `deadline` has
    * passed.
    */
  def settle[A](interval: FiniteDuration, deadline: FiniteDuration)(read: () => A)(settled: A => Boolean): A = {
    val end = System.nanoTime() + deadline.toNanos
    var previous = read()
    var done = false
    while (!done) {
      if (System.nanoTime() > end) throw new TimeoutException(s"not settled after $deadline, last read: $previous")
      Thread.sleep(interval.toMillis)
      val current = read()
      done = current == previous && settled(current)
      previous = current
    }
    previous
  }
}
