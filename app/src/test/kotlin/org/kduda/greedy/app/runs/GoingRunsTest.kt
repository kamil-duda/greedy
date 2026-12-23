package org.kduda.greedy.app.runs

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.apache.spark.sql.SparkSession
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.domain.RunId

class GoingRunsTest {
	private val sessions = mockk<SparkSessions>(relaxed = true)
	private val going = GoingRuns(sessions)
	private val run = testRun(1)
	private val session = mockk<SparkSession>()

	@Test
	fun `a run that is stopped hears of it at its next check, the others do not`() {
		going.add(run.id)
		going.add(RunId(2))
		going.check(run.id)
		going.isStopped(run.id) shouldBe false

		going.stop(run.id)

		shouldThrow<Stopped> { going.check(run.id) }
		going.isStopped(run.id) shouldBe true
		going.check(RunId(2))
	}

	@Test
	fun `stopping a run that is not going does nothing, now or later`() {
		going.stop(run.id)
		going.add(run.id)
		going.check(run.id)

		going.remove(run.id)
		going.isStopped(run.id) shouldBe false
		going.ids() shouldBe emptySet()
	}

	@Test
	fun `what a stopped run does in Spark is interrupted again and again until it has ended`() {
		going.add(run.id)
		going.opened(run, session)
		going.interrupt()
		verify(exactly = 0) { sessions.interrupt(any(), any()) }

		going.stop(run.id)
		going.interrupt()
		going.interrupt()
		verify(exactly = 2) { sessions.interrupt(run, session) }

		going.closing(run)
		going.interrupt()
		verify(exactly = 2) { sessions.interrupt(run, session) }
	}

	@Test
	fun `what a run does in Spark matters until it is stopped or its session is closed`() {
		going.isWorking(run.id) shouldBe false
		going.add(run.id)
		going.isWorking(run.id) shouldBe true
		going.closing(run)
		going.isWorking(run.id) shouldBe false

		going.add(run.id)
		going.stop(run.id)
		going.isWorking(run.id) shouldBe false
	}

	@Test
	fun `a run stopped before it has a session is interrupted once it has one`() {
		going.add(run.id)
		going.stop(run.id)
		going.interrupt()
		verify(exactly = 0) { sessions.interrupt(any(), any()) }

		going.opened(run, session)
		going.interrupt()
		verify { sessions.interrupt(run, session) }
	}
}
