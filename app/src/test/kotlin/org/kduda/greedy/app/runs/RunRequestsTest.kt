package org.kduda.greedy.app.runs

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.OwnerLocks
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import java.util.UUID

class RunRequestsTest {
	private val owner = OwnerId(3)
	private val dataset = DatasetId(7)
	private val runs = mockk<RunRepository>()
	private val datasets = mockk<DatasetRepository>()
	private val queue = mockk<RunQueue>(relaxed = true)
	private val requests =
		RunRequests(
			runs,
			datasets,
			queue,
			OwnerLocks(),
			GreedyProperties(limits = GreedyProperties.Limits(waitingSearchesPerUser = 2)),
		)

	private val new = NewRun(RunId(8), UUID.randomUUID())

	private fun submit() = requests.submit(owner, dataset, Mode.DECISION_TABLE, Heuristic.LOG)

	@Test
	fun `a search is queued, then the queue looks whether it can start`() {
		every { runs.waiting(owner) } returns 1
		every { runs.create(owner, dataset, Mode.DECISION_TABLE, Heuristic.LOG) } returns new

		submit() shouldBe new

		verifyOrder {
			runs.create(owner, dataset, Mode.DECISION_TABLE, Heuristic.LOG)
			queue.dispatch()
		}
	}

	@Test
	fun `one search too many is refused`() {
		every { runs.waiting(owner) } returns 2

		val refusal = shouldThrow<LimitReached> { submit() }

		refusal.limit shouldBe Limit.WAITING_SEARCHES
		refusal.maximum shouldBe "2"
		verify(exactly = 0) { runs.create(any(), any(), any(), any()) }
	}

	@Test
	fun `a file that is not there, or on its way out, is not found, a refused one has no searches`() {
		every { runs.waiting(owner) } returns 0
		every { runs.create(any(), any(), any(), any()) } returns null

		every { datasets.find(owner, dataset) } returns null
		shouldThrow<NotFound> { submit() }
		every { datasets.find(owner, dataset) } returns dataset(DatasetStatus.DELETING)
		shouldThrow<NotFound> { submit() }
		every { datasets.find(owner, dataset) } returns dataset(DatasetStatus.FAILED)
		shouldThrow<NotReady> { submit() }

		verify(exactly = 0) { queue.dispatch() }
	}

	@Test
	fun `users stop their own searches only`() {
		every { runs.find(owner, RunId(8)) } returns testRun(8)
		requests.stop(owner, RunId(8))
		verify { queue.stop(RunId(8)) }

		every { runs.find(OwnerId(4), RunId(8)) } returns null
		shouldThrow<NotFound> { requests.stop(OwnerId(4), RunId(8)) }
		verify(exactly = 1) { queue.stop(any()) }
	}

	private fun dataset(status: DatasetStatus) = testDataset(dataset, owner, status)
}
