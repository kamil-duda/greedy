package org.kduda.greedy.app.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class OwnerLocksTest {
	private val locks = OwnerLocks()

	@Test
	fun `one owner's work goes one at a time`() {
		var counter = 0
		val threads =
			List(8) {
				thread {
					repeat(2000) {
						locks.withLock(OwnerId(7)) {
							val read = counter
							if (read % 100 == 0) Thread.yield()
							counter = read + 1
						}
					}
				}
			}
		threads.forEach { it.join() }

		counter shouldBe 16_000
	}

	@Test
	fun `another owner does not wait, and a failure lets the next one in`() {
		val inside = CountDownLatch(1)
		val done = CountDownLatch(1)
		val holder =
			thread {
				locks.withLock(OwnerId(1)) {
					inside.countDown()
					done.await(10, TimeUnit.SECONDS)
				}
			}
		inside.await(10, TimeUnit.SECONDS) shouldBe true

		locks.withLock(OwnerId(2)) { "went on" } shouldBe "went on"

		done.countDown()
		holder.join()
		shouldThrow<IllegalStateException> { locks.withLock(OwnerId(1)) { error("inside") } }
		locks.withLock(OwnerId(1)) { 5 } shouldBe 5
	}
}
