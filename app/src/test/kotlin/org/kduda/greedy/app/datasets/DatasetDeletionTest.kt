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
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.dao.DataAccessResourceFailureException

class DatasetDeletionTest {
	private val owner = OwnerId(3)
	private val id = DatasetId(7)
	private val datasets = mockk<DatasetRepository>()
	private val content = mockk<DeletionRepository>(relaxed = true)
	private val parts = mockk<UploadParts>(relaxed = true)
	private val properties = GreedyProperties(storage = GreedyProperties.Storage(deleteBatchRows = 100))
	private val deletion = DatasetDeletion(SyncTaskExecutor(), datasets, content, parts, properties)

	@Test
	fun `runs go first, then the rows in batches, the parts, the original with the dataset last`() {
		every { datasets.markDeleting(owner, id) } returns DatasetStatus.READY
		every { content.hasRunningRun(id) } returns false
		every { content.runs(id) } returns listOf(RunId(1), RunId(2))
		every { content.rowNumbers(id) } returns 1L..250L
		every { content.uploadId(id) } returns "u"

		deletion.request(owner, id) shouldBe true

		verifyOrder {
			content.cancelQueuedRuns(id)
			content.deleteRun(RunId(1))
			content.deleteRun(RunId(2))
			content.deleteRows(id, 1, 101)
			content.deleteRows(id, 101, 201)
			content.deleteRows(id, 201, 301)
			parts.delete("u")
			content.deleteDataset(id)
		}
		verify(exactly = 3) { content.deleteRows(any(), any(), any()) }
	}

	@Test
	fun `a dataset without rows or an upload is deleted too`() {
		every { content.hasRunningRun(id) } returns false
		every { content.rowNumbers(id) } returns null
		every { content.uploadId(id) } returns null

		deletion.submit(id)

		verify(exactly = 0) { content.deleteRows(any(), any(), any()) }
		verify(exactly = 0) { parts.delete(any()) }
		verify { content.deleteDataset(id) }
	}

	@Test
	fun `nothing is deleted while a run is going`() {
		every { content.hasRunningRun(id) } returns true

		deletion.submit(id)

		verify { content.cancelQueuedRuns(id) }
		verify(exactly = 0) { content.deleteRun(any()) }
		verify(exactly = 0) { content.deleteDataset(any()) }
	}

	@Test
	fun `another owner's dataset is not touched, one being deleted is not deleted twice`() {
		every { datasets.markDeleting(owner, id) } returns null
		deletion.request(owner, id) shouldBe false

		every { datasets.markDeleting(owner, id) } returns DatasetStatus.DELETING
		deletion.request(owner, id) shouldBe true

		verify(exactly = 0) { content.cancelQueuedRuns(any()) }
	}

	@Test
	fun `a failing job leaves the dataset for the next start`() {
		every { content.hasRunningRun(id) } throws DataAccessResourceFailureException("down")

		deletion.submit(id)

		verify(exactly = 0) { content.deleteDataset(any()) }
	}
}
