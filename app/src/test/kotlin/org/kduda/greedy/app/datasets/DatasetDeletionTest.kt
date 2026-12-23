package org.kduda.greedy.app.datasets

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.springframework.context.ApplicationEventPublisher

class DatasetDeletionTest {
	private val owner = OwnerId(3)
	private val id = DatasetId(7)
	private val content = mockk<DeletionRepository>(relaxed = true)
	private val parts = mockk<UploadParts>(relaxed = true)
	private val properties = GreedyProperties(storage = GreedyProperties.Storage(deleteBatchRows = 100))
	private val events = mockk<ApplicationEventPublisher>(relaxed = true)
	private val job = DeletionJob(content, parts, events, properties)

	@Test
	fun `a dataset is marked, then submitted, another owner's is not touched`() {
		val datasets = mockk<DatasetRepository>()
		val jobs = mockk<StorageJobs>(relaxed = true)
		val deletion = DatasetDeletion(datasets, jobs, events)
		every { datasets.markDeleting(owner, id) } returns DatasetStatus.READY
		deletion.request(owner, id) shouldBe true
		verifyOrder {
			datasets.markDeleting(owner, id)
			events.publishEvent(DatasetDeleting(id))
			jobs.submit(id)
		}

		every { datasets.markDeleting(owner, id) } returns null
		deletion.request(owner, id) shouldBe false
		verify(exactly = 1) { jobs.submit(any()) }
	}

	@Test
	fun `everything of an owner is marked, then submitted`() {
		val datasets = mockk<DatasetRepository>()
		val jobs = mockk<StorageJobs>(relaxed = true)
		every { datasets.markAllDeleting(owner) } returns listOf(id, DatasetId(8))

		DatasetDeletion(datasets, jobs, events).requestAll(owner)

		for (each in listOf(id, DatasetId(8))) {
			verify { events.publishEvent(DatasetDeleting(each)) }
			verify { jobs.submit(each) }
		}
	}

	@Test
	fun `runs go first, then the rows in batches, the parts, the original with the dataset last`() {
		every { content.hasRunningRun(id) } returns false
		every { content.runs(id) } returns listOf(RunId(1), RunId(2))
		every { content.rowNumbers(id) } returns 1L..250L
		every { content.uploadId(id) } returns "u"
		every { content.deleteDataset(id) } returns owner

		job.run(id)

		verifyOrder {
			content.cancelQueuedRuns(id)
			content.deleteRun(RunId(1))
			content.deleteRun(RunId(2))
			content.deleteRows(id, 1, 101)
			content.deleteRows(id, 101, 201)
			content.deleteRows(id, 201, 301)
			parts.delete("u")
			content.deleteDataset(id)
			events.publishEvent(DatasetDeleted(owner))
		}
		verify(exactly = 3) { content.deleteRows(any(), any(), any()) }
	}

	@Test
	fun `a dataset without rows or an upload is deleted too, and one that is gone is not announced`() {
		every { content.hasRunningRun(id) } returns false
		every { content.rowNumbers(id) } returns null
		every { content.uploadId(id) } returns null
		// another pass was faster
		every { content.deleteDataset(id) } returns null

		job.run(id)

		verify(exactly = 0) { content.deleteRows(any(), any(), any()) }
		verify(exactly = 0) { parts.delete(any()) }
		verify { content.deleteDataset(id) }
		verify(exactly = 0) { events.publishEvent(any<Any>()) }
	}

	@Test
	fun `nothing is deleted while a run is going`() {
		every { content.hasRunningRun(id) } returns true

		job.run(id)

		verify { content.cancelQueuedRuns(id) }
		verify(exactly = 0) { content.deleteRun(any()) }
		verify(exactly = 0) { content.deleteDataset(any()) }
	}
}
