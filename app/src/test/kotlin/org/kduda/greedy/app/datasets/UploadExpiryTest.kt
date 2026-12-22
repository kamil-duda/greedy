package org.kduda.greedy.app.datasets

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import me.desair.tus.server.TusFileUploadService
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.domain.DatasetId

class UploadExpiryTest {
	private val tus = mockk<TusFileUploadService>(relaxed = true)
	private val parts = mockk<UploadParts>(relaxed = true)
	private val progress = mockk<DatasetProgress>(relaxed = true)
	private val expiry = UploadExpiry(tus, parts, progress)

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

		expiry.expire()

		verifyOrder {
			tus.cleanup()
			progress.deleteUploading(DatasetId(1))
		}
		verify(exactly = 1) { progress.deleteUploading(any()) }
	}

	@Test
	fun `complete parts go unless their dataset still waits to be stored`() {
		every { parts.complete() } returns setOf("uploading", "storing", "preparing", "ready")
		every { parts.state(any()) } returns UploadState("x.csv", 3, 3)
		every { progress.unfinished() } returns
			listOf(
				UnfinishedDataset(DatasetId(1), DatasetStatus.UPLOADING, "uploading"),
				UnfinishedDataset(DatasetId(2), DatasetStatus.STORING, "storing"),
				UnfinishedDataset(DatasetId(3), DatasetStatus.PREPARING, "preparing"),
			)

		expiry.expire()

		verify { parts.delete("preparing") }
		verify { parts.delete("ready") }
		verify(exactly = 2) { parts.delete(any()) }
	}
}
