package org.kduda.greedy.app.datasets

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.domain.DatasetId
import org.springframework.core.task.TaskExecutor
import org.springframework.dao.DataAccessResourceFailureException
import java.io.IOException

class StorageJobsTest {
	private val id = DatasetId(7)
	private val parts = mockk<UploadParts>(relaxed = true)
	private val progress = mockk<DatasetProgress>(relaxed = true)
	private val store = mockk<DatasetStore>(relaxed = true)
	private val ingestion = mockk<Ingestion>(relaxed = true)
	private val deletion = mockk<DeletionJob>(relaxed = true)

	/** Jobs wait here until [runJobs]. */
	private val waiting = ArrayDeque<Runnable>()
	private val jobs = StorageJobs(TaskExecutor(waiting::add), parts, progress, store, ingestion, deletion)

	@Test
	fun `a complete upload is stored, its parts are deleted, then its rows are prepared`() {
		unfinished(DatasetStatus.STORING)
		every { parts.open("u") } returns "abc".byteInputStream()

		jobs.submit(id)
		runJobs()

		verifyOrder {
			store.storeOriginal(id, any())
			parts.delete("u")
			ingestion.prepare(id)
		}
	}

	@Test
	fun `a file whose parts are gone is lost, one that cannot be stored has failed and leaves no parts`() {
		unfinished(DatasetStatus.STORING)
		every { parts.open("u") } returns null
		jobs.submit(id)
		runJobs()
		verify { progress.failed(id, "upload-lost", emptyList()) }

		every { parts.open("u") } returns "abc".byteInputStream()
		every { store.storeOriginal(id, any()) } throws IOException("disk gone")
		jobs.submit(id)
		runJobs()
		verifyOrder {
			progress.failed(id, "internal", emptyList())
			parts.delete("u")
		}
		verify(exactly = 0) { ingestion.prepare(any()) }
	}

	@Test
	fun `while the database is away the parts stay, and the next job stores them`() {
		unfinished(DatasetStatus.STORING)
		every { parts.open("u") } answers { "abc".byteInputStream() }
		every { store.storeOriginal(id, any()) } throws DataAccessResourceFailureException("away")
		every { progress.failed(id, any(), any()) } throws DataAccessResourceFailureException("away")
		jobs.submit(id)
		runJobs()
		verify(exactly = 0) { parts.delete(any()) }

		every { store.storeOriginal(id, any()) } returns Unit
		jobs.submit(id)
		runJobs()
		verify { ingestion.prepare(id) }
	}

	@Test
	fun `a file that is stored goes on although its parts cannot be deleted`() {
		unfinished(DatasetStatus.STORING)
		every { parts.open("u") } returns "abc".byteInputStream()
		every { parts.delete("u") } throws IOException("busy")

		jobs.submit(id)
		runJobs()

		verify { ingestion.prepare(id) }
		verify(exactly = 0) { progress.failed(any(), any(), any()) }
	}

	@Test
	fun `a dataset has one job at a time, which looks at it again when it was submitted meanwhile`() {
		every { progress.unfinished(id) } returnsMany
			listOf(UnfinishedDataset(id, DatasetStatus.PREPARING, "u"), UnfinishedDataset(id, DatasetStatus.DELETING, "u"))
		every { ingestion.prepare(id) } answers { jobs.submit(id) }

		jobs.submit(id)
		jobs.submit(id)
		waiting shouldHaveSize 1
		runJobs()

		waiting.shouldBeEmpty()
		verifyOrder {
			ingestion.prepare(id)
			deletion.run(id)
		}
		jobs.submit(id)
		waiting shouldHaveSize 1
	}

	@Test
	fun `each dataset goes on from its status, and a failing job does not stop the others`() {
		val states = mapOf("u3" to UploadState("x.csv", 3, 3), "u4" to UploadState("x.csv", 3, 2), "u5" to null)
		every { parts.state(any()) } answers { states[firstArg()] }
		every { parts.open(any()) } answers { "abc".byteInputStream() }
		every { progress.uploaded(DatasetId(3)) } returns true
		every { deletion.run(DatasetId(1)) } throws DataAccessResourceFailureException("away")
		all(
			UnfinishedDataset(DatasetId(1), DatasetStatus.DELETING, "u1"),
			UnfinishedDataset(DatasetId(2), DatasetStatus.PREPARING, null),
			UnfinishedDataset(DatasetId(3), DatasetStatus.UPLOADING, "u3"),
			UnfinishedDataset(DatasetId(4), DatasetStatus.UPLOADING, "u4"),
			UnfinishedDataset(DatasetId(5), DatasetStatus.UPLOADING, "u5"),
			UnfinishedDataset(DatasetId(6), DatasetStatus.UPLOADING, null),
		)

		jobs.recover()
		runJobs()

		verify { ingestion.prepare(DatasetId(2)) }
		verify(exactly = 1) { store.storeOriginal(any(), any()) }
		verify { store.storeOriginal(DatasetId(3), any()) }
	}

	@Test
	fun `a dataset that is done meanwhile is left alone`() {
		every { progress.unfinished(id) } returns null

		jobs.submit(id)
		runJobs()

		verify(exactly = 0) { progress.failed(any(), any(), any()) }
	}

	@Test
	fun `the regular check leaves out a dataset that another thread is storing without an upload`() {
		all(
			UnfinishedDataset(DatasetId(1), DatasetStatus.STORING, null),
			UnfinishedDataset(DatasetId(2), DatasetStatus.PREPARING, "u2"),
			UnfinishedDataset(DatasetId(3), DatasetStatus.DELETING, null),
		)

		jobs.recheck()
		runJobs()

		verify { ingestion.prepare(DatasetId(2)) }
		verify { deletion.run(DatasetId(3)) }
		verify(exactly = 0) { progress.failed(any(), any(), any()) }
	}

	private fun unfinished(status: DatasetStatus) = all(UnfinishedDataset(id, status, "u"))

	private fun all(vararg datasets: UnfinishedDataset) {
		every { progress.unfinished() } returns datasets.toList()
		for (dataset in datasets) every { progress.unfinished(dataset.id) } returns dataset
	}

	private fun runJobs() {
		while (waiting.isNotEmpty()) waiting.removeFirst().run()
	}
}
