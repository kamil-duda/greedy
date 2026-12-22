package org.kduda.greedy.app.datasets

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.DatasetId
import org.springframework.transaction.TransactionStatus
import java.io.IOException

class IngestionTest {
	private val id = DatasetId(7)
	private val datasets = mockk<DatasetRepository>(relaxed = true)
	private val largeObjects = mockk<LargeObjects>()
	private val rows = mockk<RowCopy>(relaxed = true)
	private val status = mockk<TransactionStatus>(relaxed = true)
	private val transactions = FakeTransactions(status)
	private val ingestion = Ingestion(datasets, largeObjects, rows, transactions, GreedyProperties())

	@Test
	fun `a good file ends READY with its columns and row count, then the rows are analyzed`() {
		stored("a,d\n1,y\n2,n\n")
		every { rows.copy(id, any()) } answers { secondArg<Sequence<UploadRow>>().count().toLong() }
		every { datasets.ready(id, any(), any()) } returns true

		ingestion.prepare(id)

		verify { datasets.ready(id, listOf("a", "d"), 2) }
		verify { rows.analyze() }
		verify(exactly = 0) { datasets.failed(any(), any(), any()) }
		verify(exactly = 0) { status.setRollbackOnly() }
	}

	@Test
	fun `a refused file ends FAILED with its problem, never READY`() {
		stored("a,a\n1,2\n")

		ingestion.prepare(id)

		verify { datasets.failed(id, "duplicate-column-names", listOf("a")) }
		verify(exactly = 0) { datasets.ready(any(), any(), any()) }
		verify(exactly = 0) { rows.analyze() }
	}

	@Test
	fun `any other failure ends FAILED as internal, without details`() {
		every { datasets.originalToPrepare(id) } returns OID
		every { largeObjects.open(OID) } throws IOException("disk gone")

		ingestion.prepare(id)

		verify { datasets.failed(id, "internal", emptyList()) }
	}

	@Test
	fun `a dataset that is not PREPARING is left alone, one that stops being so is rolled back`() {
		every { datasets.originalToPrepare(id) } returns null
		ingestion.prepare(id)
		verify(exactly = 0) { rows.copy(any(), any()) }

		stored("a,d\n1,y\n")
		every { datasets.ready(id, any(), any()) } returns false
		ingestion.prepare(id)
		verify { status.setRollbackOnly() }
		verify(exactly = 0) { datasets.failed(any(), any(), any()) }
	}

	private fun stored(text: String) {
		every { datasets.originalToPrepare(id) } returns OID
		every { largeObjects.open(OID) } returns text.byteInputStream()
	}

	private companion object {
		const val OID = 42L
	}
}
