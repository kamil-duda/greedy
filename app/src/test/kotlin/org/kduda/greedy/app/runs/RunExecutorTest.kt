package org.kduda.greedy.app.runs

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.apache.spark.sql.SparkSession
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.util.unit.DataSize
import java.time.Instant

class RunExecutorTest {
	private val owner = OwnerId(3)
	private val dataset = dataset(DatasetStatus.READY)
	private val run =
		Run(RunId(5), owner, dataset.id, Mode.DECISION_TABLE, Heuristic.M, RunStatus.QUEUED, null, Instant.EPOCH)
	private val statistics =
		listOf(RunStatistics(1, 2, 1, 4, 5, 1, 3, 4), RunStatistics(0, 1, 7, 7, 7, 2, 2, 2))

	private val runs = mockk<RunRepository>(relaxed = true)
	private val datasets = mockk<DatasetRepository>()
	private val sessions = mockk<SparkSessions>(relaxed = true)
	private val session = mockk<SparkSession>()
	private val induction = mockk<StoredInduction>()
	private val deletion = mockk<DatasetDeletion>(relaxed = true)
	private val executor = RunExecutor(runs, datasets, sessions, induction, deletion)

	init {
		every { runs.find(owner, run.id) } returns run
		every { runs.start(run.id) } returns true
		every { runs.storedRules(run.id) } returns 3
		every { datasets.find(owner, dataset.id) } returns dataset
		every { sessions.open(run) } returns session
		every { induction.induce(session, run, dataset) } returns statistics
	}

	@Test
	fun `a run starts, induces in a session of its own, and succeeds with its statistics`() {
		executor.execute(owner, run.id)

		verifyOrder {
			runs.start(run.id)
			sessions.open(run)
			induction.induce(session, run, dataset)
			sessions.close(run, session)
			runs.storedRules(run.id)
			runs.succeeded(run.id, statistics)
		}
		verify(exactly = 0) { runs.failed(any(), any()) }
		verify(exactly = 0) { deletion.submit(any()) }
	}

	@Test
	fun `a run that fails while its rules are written stops Spark, then deletes the rules, then says so`() {
		every { induction.induce(session, run, dataset) } throws IllegalStateException("no space left")

		executor.execute(owner, run.id)

		verifyOrder {
			sessions.close(run, session)
			runs.discard(run.id)
			runs.failed(run.id, "internal")
		}
		verify(exactly = 0) { runs.succeeded(any(), any()) }
	}

	@Test
	fun `a run whose session cannot be opened fails`() {
		every { sessions.open(run) } throws IllegalStateException("unreachable")

		executor.execute(owner, run.id)

		verify { runs.failed(run.id, "internal") }
	}

	@Test
	fun `a run with more rules stored than induced fails`() {
		every { runs.storedRules(run.id) } returns 4

		executor.execute(owner, run.id)

		verifyOrder {
			runs.discard(run.id)
			runs.failed(run.id, "internal")
		}
		verify(exactly = 0) { runs.succeeded(any(), any()) }
	}

	@Test
	fun `a dataset deleted during the run is submitted again when the run ends, whichever way it ends`() {
		every { datasets.find(owner, dataset.id) } returnsMany
			listOf(dataset, dataset(DatasetStatus.DELETING), dataset, dataset(DatasetStatus.DELETING))

		executor.execute(owner, run.id)
		verifyOrder {
			runs.succeeded(run.id, statistics)
			deletion.submit(dataset.id)
		}

		every { induction.induce(session, run, dataset) } throws IllegalStateException("stopped")
		executor.execute(owner, run.id)
		verifyOrder {
			runs.failed(run.id, "internal")
			deletion.submit(dataset.id)
		}
	}

	@Test
	fun `a run that does not wait any more is refused, another owner's is not found`() {
		every { runs.start(run.id) } returns false
		shouldThrow<NotReady> { executor.execute(owner, run.id) }

		val other = OwnerId(4)
		every { runs.find(other, run.id) } returns null
		shouldThrow<NotFound> { executor.execute(other, run.id) }

		verify(exactly = 0) { sessions.open(any()) }
	}

	@Test
	fun `a run is created on a READY dataset of its owner only`() {
		every { runs.create(owner, dataset.id, Mode.DECISION_TABLE, Heuristic.LOG) } returns RunId(8)
		executor.create(owner, dataset.id, Mode.DECISION_TABLE, Heuristic.LOG) shouldBe RunId(8)

		every { runs.create(any(), any(), any(), any()) } returns null
		shouldThrow<NotReady> { executor.create(owner, dataset.id, Mode.DECISION_TABLE, Heuristic.LOG) }
		every { datasets.find(owner, dataset.id) } returns null
		shouldThrow<NotFound> { executor.create(owner, dataset.id, Mode.DECISION_TABLE, Heuristic.LOG) }
	}

	@Test
	fun `what a stopped app left running is stopped in Spark, emptied and failed`() {
		val left = listOf(run.copy(id = RunId(1)), run.copy(id = RunId(2)))
		every { runs.running() } returns left

		executor.recover()

		for (run in left) {
			verifyOrder {
				sessions.release(run)
				runs.discard(run.id)
				runs.failed(run.id, "interrupted")
			}
		}
	}

	@Test
	fun `a dataset is read in more parts the larger its file, up to the limit`() {
		val spark = GreedyProperties.Spark(bytesPerReadPartition = DataSize.ofBytes(100), maxReadPartitions = 4)

		listOf(0L, 1L, 100L, 101L, 400L, 401L, Long.MAX_VALUE).map(spark::readPartitions) shouldBe
			listOf(1, 1, 1, 2, 4, 4, 4)
	}

	private fun dataset(status: DatasetStatus) =
		Dataset(
			id = DatasetId(7),
			owner = owner,
			name = "x.csv",
			status = status,
			sizeBytes = 10,
			columns = listOf("a", "d"),
			rowCount = 2,
			errorCode = null,
			errorArgs = emptyList(),
			uploadedAt = Instant.EPOCH,
		)
}
