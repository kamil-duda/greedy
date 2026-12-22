package org.kduda.greedy.app.datasets

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import me.desair.tus.server.TusFileUploadService
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.domain.DatasetId
import org.springframework.core.task.SyncTaskExecutor
import java.io.IOException

class StorageJobsTest {
	private val id = DatasetId(7)
	private val tus = mockk<TusFileUploadService>(relaxed = true)
	private val parts = mockk<UploadParts>(relaxed = true)
	private val progress = mockk<DatasetProgress>(relaxed = true)
	private val store = mockk<DatasetStore>(relaxed = true)
	private val ingestion = mockk<Ingestion>(relaxed = true)
	private val jobs = StorageJobs(SyncTaskExecutor(), tus, parts, progress, store, ingestion)

	@Test
	fun `a hand-over stores the parts, deletes them, then prepares`() {
		every { progress.uploadId(id) } returns "u"
		every { parts.open("u") } returns "abc".byteInputStream()

		jobs.handOver(id)

		verifyOrder {
			store.storeOriginal(id, any())
			parts.delete("u")
			ingestion.prepare(id)
		}
	}

	@Test
	fun `a hand-over without its parts loses the upload, a failing one is internal`() {
		every { progress.uploadId(id) } returns "u"
		every { parts.open("u") } returns null
		jobs.handOver(id)
		verify { progress.failed(id, "upload-lost", emptyList()) }

		every { parts.open("u") } returns "abc".byteInputStream()
		every { store.storeOriginal(id, any()) } throws IOException("disk gone")
		jobs.handOver(id)
		verify { progress.failed(id, "internal", emptyList()) }
		verify(exactly = 0) { ingestion.prepare(any()) }
	}

	@Test
	fun `recovery resumes each dataset where it stopped`() {
		fun unfinished(
			number: Long,
			status: DatasetStatus,
		) = UnfinishedDataset(DatasetId(number), status, "u$number")
		every { progress.unfinished() } returns
			listOf(
				unfinished(1, DatasetStatus.STORING),
				unfinished(2, DatasetStatus.PREPARING),
				unfinished(3, DatasetStatus.UPLOADING),
				unfinished(4, DatasetStatus.UPLOADING),
				unfinished(5, DatasetStatus.UPLOADING),
			)
		every { progress.uploadId(any()) } answers { "u${firstArg<Long>()}" }
		every { parts.open(any()) } answers { "abc".byteInputStream() }
		every { parts.state("u3") } returns UploadState("x.csv", 3, 3)
		every { parts.state("u4") } returns UploadState("x.csv", 3, 2)
		every { parts.state("u5") } returns null
		every { progress.uploaded(DatasetId(3)) } returns true

		jobs.recover()

		verify { store.storeOriginal(DatasetId(1), any()) }
		verify { ingestion.prepare(DatasetId(2)) }
		verify { store.storeOriginal(DatasetId(3), any()) }
		verify(exactly = 0) { store.storeOriginal(DatasetId(4), any()) }
		verify(exactly = 0) { store.storeOriginal(DatasetId(5), any()) }
	}

	@Test
	fun `expiry removes the datasets whose uploads tus has dropped`() {
		every { progress.unfinished() } returns
			listOf(
				UnfinishedDataset(DatasetId(1), DatasetStatus.UPLOADING, "u1"),
				UnfinishedDataset(DatasetId(2), DatasetStatus.UPLOADING, "u2"),
				UnfinishedDataset(DatasetId(3), DatasetStatus.PREPARING, "u3"),
			)
		every { parts.state("u1") } returns null
		every { parts.state("u2") } returns UploadState("x.csv", 3, 2)
		every { parts.state("u3") } returns null

		jobs.expire()

		verifyOrder {
			tus.cleanup()
			progress.deleteUploading(DatasetId(1))
		}
		verify(exactly = 1) { progress.deleteUploading(any()) }
	}
}
