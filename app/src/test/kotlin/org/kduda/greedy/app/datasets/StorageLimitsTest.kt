package org.kduda.greedy.app.datasets

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.OwnerLocks
import org.springframework.util.unit.DataSize

class StorageLimitsTest {
	private val owner = OwnerId(3)
	private val datasets = mockk<DatasetRepository>()

	private fun limits(storage: DataSize = DataSize.ofBytes(1000)) =
		StorageLimits(
			datasets,
			OwnerLocks(),
			GreedyProperties(limits = GreedyProperties.Limits(filesPerUser = 3, storagePerUser = storage)),
		)

	private fun used(
		files: Int,
		bytes: Long,
	) {
		every { datasets.usage(owner) } returns Usage(files, bytes)
	}

	private fun refusal(
		additional: Long,
		limits: StorageLimits = limits(),
	) = shouldThrow<LimitReached> { limits.adding(owner, additional) { error("must not be added") } }

	@Test
	fun `exactly the limit fits, a file or a byte more does not`() {
		used(files = 2, bytes = 900)
		limits().adding(owner, 100) { "added" } shouldBe "added"
		refusal(101).limit shouldBe Limit.STORAGE

		used(files = 3, bytes = 0)
		refusal(0).let {
			it.limit shouldBe Limit.FILES
			it.maximum shouldBe "3"
		}
	}

	@Test
	fun `a length that would overflow does not slip through`() {
		used(files = 0, bytes = 900)
		refusal(Long.MAX_VALUE).limit shouldBe Limit.FILE_SIZE
	}

	@Test
	fun `a file that is too large is told so, however much room there is`() {
		used(files = 0, bytes = 0)
		val limits = limits(DataSize.ofTerabytes(1))

		refusal(DataSize.ofGigabytes(4).toBytes() + 1, limits).run {
			limit shouldBe Limit.FILE_SIZE
			maximum shouldBe "4 GB"
		}
		limits.adding(owner, DataSize.ofGigabytes(4).toBytes()) { "added" } shouldBe "added"
	}

	@ParameterizedTest
	@CsvSource("3GB,3 GB", "1536MB,1536 MB", "1MB,1 MB", "2KB,2 KB", "1000B,1000 B")
	fun `the limit is told in the unit that fits it`(
		limit: String,
		told: String,
	) {
		used(files = 0, bytes = 0)
		val storage = DataSize.parse(limit)
		refusal(storage.toBytes() + 1, limits(storage)).maximum shouldBe told
	}
}
