package org.kduda.greedy.app.runs

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.datasets.DatasetDeleting
import org.kduda.greedy.app.datasets.DatasetReady
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.RunId
import org.springframework.dao.DataAccessResourceFailureException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class RunQueueTest {
	/** What the database would hold. */
	private val waiting = ConcurrentLinkedDeque<Run>()
	private val progress =
		mockk<RunProgress> {
			every { next() } answers { waiting.peek() }
			every { start(any()) } answers { waiting.removeIf { it.id.value == firstArg<Long>() } }
			every { running() } returns emptyList()
		}

	/** The runs that have started, and the gate each waits at. */
	private val started = CopyOnWriteArrayList<Long>()
	private val gates = ConcurrentHashMap<Long, CountDownLatch>()
	private val atOnce = AtomicInteger()
	private val most = AtomicInteger()
	private val executor =
		mockk<RunExecutor> {
			every { execute(any()) } answers {
				val id = firstArg<Run>().id.value
				most.accumulateAndGet(atOnce.incrementAndGet(), ::maxOf)
				started += id
				gate(id).await(WAIT_SECONDS, TimeUnit.SECONDS)
				atOnce.decrementAndGet()
				if (id == THROWS) error("nobody expected this")
			}
			every { abandon(any()) } answers { }
		}
	private val going = GoingRuns(mockk(relaxed = true))
	private val queue =
		RunQueue(progress, executor, going, GreedyProperties(searches = GreedyProperties.Searches(atOnce = 2)))

	private fun gate(id: Long) = gates.computeIfAbsent(id) { CountDownLatch(1) }

	private fun run(id: Long) = testRun(id, RunStatus.QUEUED)

	private fun eventually(condition: () -> Boolean) = SparkStack.eventually(WAIT_SECONDS.toInt(), condition) shouldBe true

	@AfterEach
	fun openGates() = (1L..MANY).forEach { gate(it).countDown() }

	@Test
	fun `only so many go at once, the next one when a place is free`() {
		waiting += listOf(run(1), run(2), run(3))

		queue.dispatch()
		eventually { started.size == 2 }
		queue.dispatch()
		waiting.map { it.id.value } shouldContainExactly listOf(3)

		gate(1).countDown()
		eventually { started.size == 3 }
		started shouldContainExactlyInAnyOrder listOf(1, 2, 3)
		most.get() shouldBe 2
	}

	@Test
	fun `a run that throws frees its place`() {
		waiting += listOf(run(THROWS), run(2), run(3))
		queue.dispatch()
		eventually { started.size == 2 }

		gate(THROWS).countDown()

		eventually { 3L in started }
	}

	@Test
	fun `however many ask at once, each run starts once and never too many`() {
		waiting += (1..MANY).map(::run)
		openGates()

		List(8) { thread { repeat(20) { queue.dispatch() } } }.forEach { it.join() }

		eventually { started.size >= MANY }
		started.toList() shouldContainExactlyInAnyOrder (1..MANY).toList()
		(most.get() <= 2) shouldBe true
	}

	@Test
	fun `a run called off at the last moment takes no place`() {
		waiting += listOf(run(1), run(2), run(3))
		every { progress.start(RunId(1)) } answers {
			waiting.removeIf { it.id.value == 1L }
			false
		}

		queue.dispatch()

		eventually { started.size == 2 }
		started shouldContainExactlyInAnyOrder listOf(2, 3)
	}

	@Test
	fun `a database that is away costs no place`() {
		waiting += listOf(run(1), run(2))
		every { progress.start(any()) } throws DataAccessResourceFailureException("down") andThenAnswer
			{ waiting.removeIf { it.id.value == firstArg<Long>() } }

		runCatching { queue.dispatch() }.isFailure shouldBe true
		queue.dispatch()

		eventually { started.size == 2 }
	}

	@Test
	fun `a run that nobody executes is ended, one that is going is not`() {
		waiting += run(1)
		queue.dispatch()
		eventually { started.size == 1 }
		val left = run(7).copy(status = RunStatus.RUNNING)
		every { progress.running() } returns listOf(run(1), left)
		waiting += run(2)

		queue.recheck()

		verify(exactly = 1) { executor.abandon(any()) }
		verify { executor.abandon(left) }
		eventually { started.size == 2 }
	}

	@Test
	fun `a file that is ready lets its search start, and a queue that is closed starts nothing`() {
		waiting += run(1)
		queue.on(DatasetReady(DatasetId(1)))
		eventually { started.size == 1 }

		queue.close()
		waiting += run(2)
		queue.dispatch()
		started.toList() shouldContainExactly listOf(1)
	}

	@Test
	fun `a run that waits is called off, one that is going is marked`() {
		waiting += listOf(run(1), run(2), run(3))
		queue.dispatch()
		eventually { started.size == 2 }
		every { progress.callOff(any()) } answers { firstArg<Long>() == 3L }

		queue.stop(RunId(3))
		queue.stop(RunId(1))

		going.isStopped(RunId(3)) shouldBe false
		going.isStopped(RunId(1)) shouldBe true
		going.isStopped(RunId(2)) shouldBe false
	}

	@Test
	fun `when a file is deleted its runs stop, not those of others`() {
		waiting += listOf(run(1), run(2).copy(dataset = DatasetId(2)))
		queue.dispatch()
		eventually { started.size == 2 }
		every { progress.running() } returns listOf(testRun(1), testRun(2).copy(dataset = DatasetId(2)))

		queue.on(DatasetDeleting(DatasetId(1)))

		going.isStopped(RunId(1)) shouldBe true
		going.isStopped(RunId(2)) shouldBe false
	}

	@Test
	fun `with no places nothing starts`() {
		waiting += run(1)
		RunQueue(progress, executor, going, GreedyProperties(searches = GreedyProperties.Searches(atOnce = 0))).dispatch()
		started.shouldBeEmpty()
	}

	private companion object {
		const val THROWS = 1L
		const val MANY = 40L
		const val WAIT_SECONDS = 10L
	}
}
