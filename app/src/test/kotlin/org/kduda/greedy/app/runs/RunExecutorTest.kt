package org.kduda.greedy.app.runs

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.apache.spark.sql.SparkSession
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.StorageJobs
import org.kduda.greedy.app.domain.DatasetId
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
		Run(RunId(5), owner, dataset.id, Mode.DECISION_TABLE, Heuristic.M, RunStatus.RUNNING, null, Instant.EPOCH)
	private val statistics =
		listOf(RunStatistics(1, 2, 1, 4, 5, 1, 3, 4), RunStatistics(0, 1, 7, 7, 7, 2, 2, 2))

	private val progress = mockk<RunProgress>(relaxed = true)
	private val datasets = mockk<DatasetRepository>()
	private val sessions = mockk<SparkSessions>(relaxed = true)
	private val session = mockk<SparkSession>()
	private val induction = mockk<StoredInduction>()
	private val jobs = mockk<StorageJobs>(relaxed = true)
	private val executor = RunExecutor(progress, datasets, sessions, induction, jobs)

	init {
		every { progress.storedRules(run.id) } returns 3
		every { datasets.find(owner, dataset.id) } returns dataset
		every { sessions.open(run) } returns session
		every { induction.induce(session, run, dataset) } returns statistics
	}

	@Test
	fun `a run starts, induces in a session of its own, and succeeds with its statistics`() {
		executor.execute(run)

		verifyOrder {
			sessions.open(run)
			induction.induce(session, run, dataset)
			sessions.close(run, session)
			progress.storedRules(run.id)
			progress.succeeded(run.id, statistics)
		}
		verify(exactly = 0) { progress.failed(any(), any()) }
		verify(exactly = 0) { jobs.submit(any()) }
	}

	@Test
	fun `a run that fails while its rules are written stops Spark, then deletes the rules, then says so`() {
		every { induction.induce(session, run, dataset) } throws IllegalStateException("no space left")

		executor.execute(run)

		verifyOrder {
			sessions.close(run, session)
			progress.discard(run.id)
			progress.failed(run.id, "internal")
		}
		verify(exactly = 0) { progress.succeeded(any(), any()) }
	}

	@Test
	fun `a run whose session cannot be opened fails`() {
		every { sessions.open(run) } throws IllegalStateException("unreachable")

		executor.execute(run)

		verify { progress.failed(run.id, "internal") }
	}

	@Test
	fun `a run with more rules stored than induced fails`() {
		every { progress.storedRules(run.id) } returns 4

		executor.execute(run)

		verifyOrder {
			progress.discard(run.id)
			progress.failed(run.id, "internal")
		}
		verify(exactly = 0) { progress.succeeded(any(), any()) }
	}

	@Test
	fun `a dataset deleted during the run is submitted again when the run ends, whichever way it ends`() {
		every { datasets.find(owner, dataset.id) } returnsMany
			listOf(dataset, dataset(DatasetStatus.DELETING), dataset, dataset(DatasetStatus.DELETING))

		executor.execute(run)
		verifyOrder {
			progress.succeeded(run.id, statistics)
			jobs.submit(dataset.id)
		}

		every { induction.induce(session, run, dataset) } throws IllegalStateException("stopped")
		executor.execute(run)
		verifyOrder {
			progress.failed(run.id, "internal")
			jobs.submit(dataset.id)
		}
	}

	@Test
	fun `a run that nobody executes is stopped in Spark, emptied and failed`() {
		executor.abandon(run)

		verifyOrder {
			sessions.release(run)
			progress.discard(run.id)
			progress.failed(run.id, "interrupted")
		}
		verify(exactly = 0) { jobs.submit(any()) }

		every { datasets.find(owner, dataset.id) } returns dataset(DatasetStatus.DELETING)
		executor.abandon(run)
		verify { jobs.submit(dataset.id) }
	}

	@Test
	fun `a dataset is read in more parts the larger its file, up to the limit`() {
		val spark = GreedyProperties.Spark(bytesPerReadPartition = DataSize.ofBytes(100), maxReadPartitions = 4)

		listOf(0L, 1L, 100L, 101L, 400L, 401L, Long.MAX_VALUE).map(spark::readPartitions) shouldBe
			listOf(1, 1, 1, 2, 4, 4, 4)
	}

	private fun dataset(status: DatasetStatus) = testDataset(DatasetId(7), owner, status)
}
