package org.kduda.greedy.app.datasets

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.transaction.TransactionStatus
import java.time.Instant
import java.util.UUID

class DatasetStoreTest {
	private val owner = OwnerId(1)
	private val id = DatasetId(7)
	private val datasets = mockk<DatasetRepository>()
	private val progress = mockk<DatasetProgress>()
	private val largeObjects = mockk<LargeObjects>()
	private val ingestion = mockk<Ingestion>(relaxed = true)
	private val status = mockk<TransactionStatus>(relaxed = true)
	private val transactions = FakeTransactions(status)
	private val store = DatasetStore(datasets, progress, largeObjects, ingestion, transactions)

	@Test
	fun `a dataset with a tus upload starts UPLOADING, one without starts STORING`() {
		every { datasets.insert(owner, "x.csv", 5, any(), any()) } returns NewDataset(id, UUID.randomUUID())

		store.create(owner, "x.csv", 5, "upload-1") shouldBe id
		store.create(owner, "x.csv", 5, null) shouldBe id

		verify { datasets.insert(owner, "x.csv", 5, DatasetStatus.UPLOADING, "upload-1") }
		verify { datasets.insert(owner, "x.csv", 5, DatasetStatus.STORING, null) }
	}

	@Test
	fun `an original for a dataset that is not STORING is rolled back`() {
		every { largeObjects.create(any()) } returns LargeObjects.Stored(42, 3)
		every { progress.stored(id, 42, 3) } returns true
		store.storeOriginal(id, "abc".byteInputStream())
		verify(exactly = 0) { status.setRollbackOnly() }

		every { progress.stored(id, 42, 3) } returns false
		store.storeOriginal(id, "abc".byteInputStream())
		verify { status.setRollbackOnly() }
	}

	@Test
	fun `the original of a dataset that is not the owner's is null`() {
		every { datasets.original(owner, id) } returns null
		store.openOriginal(owner, id) shouldBe null

		every { datasets.original(owner, id) } returns 42
		every { largeObjects.open(42) } returns "abc".byteInputStream()
		store.openOriginal(owner, id)?.use { it.readAllBytes().decodeToString() } shouldBe "abc"
	}

	@Test
	fun `find and store go through the owner`() {
		every { datasets.find(owner, id) } returns null
		store.find(owner, id) shouldBe null
		val dataset =
			Dataset(id, owner, "x.csv", DatasetStatus.READY, 3, listOf("a", "d"), 1, null, emptyList(), Instant.EPOCH)
		every { datasets.find(owner, id) } returns dataset
		store.find(owner, id) shouldBe dataset

		every { datasets.insert(owner, "x.csv", 0, DatasetStatus.STORING, null) } returns NewDataset(id, UUID.randomUUID())
		every { largeObjects.create(any()) } returns LargeObjects.Stored(42, 3)
		every { progress.stored(id, 42, 3) } returns true
		store.store(owner, "x.csv", "abc".byteInputStream()) shouldBe id
		verify { ingestion.prepare(id) }
	}
}
