package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.OwnerLocks
import org.springframework.stereotype.Component
import org.springframework.util.unit.DataSize

/** How many files a user may keep, and how much they may take together. */
@Component
class StorageLimits(
	private val datasets: DatasetRepository,
	private val locks: OwnerLocks,
	properties: GreedyProperties,
) {
	private val limits = properties.limits
	private val largest = properties.uploads.maxSize

	/**
	 * Runs [create], which adds a file of [bytes] bytes to [owner]'s, if it still fits. Two at once cannot both take the
	 * last place: the second waits until the first is counted.
	 *
	 * @throws LimitReached when it does not fit
	 */
	fun <T> adding(
		owner: OwnerId,
		bytes: Long,
		create: () -> T,
	): T =
		locks.withLock(owner) {
			check(owner, bytes)
			create()
		}

	private fun check(
		owner: OwnerId,
		additionalBytes: Long,
	) {
		val used = datasets.usage(owner)
		val refusal =
			when {
				additionalBytes > largest.toBytes() -> {
					LimitReached(Limit.FILE_SIZE, readable(largest))
				}

				used.files >= limits.filesPerUser -> {
					LimitReached(Limit.FILES, "${limits.filesPerUser}")
				}

				additionalBytes > limits.storagePerUser.toBytes() - used.bytes -> {
					LimitReached(Limit.STORAGE, readable(limits.storagePerUser))
				}

				else -> {
					null
				}
			}
		if (refusal != null) throw refusal
	}

	/** In the largest unit that gives a whole number. */
	private fun readable(size: DataSize): String {
		val (unit, bytes) = UNITS.firstOrNull { (_, bytes) -> size.toBytes() % bytes == 0L } ?: ("B" to 1L)
		return "${size.toBytes() / bytes} $unit"
	}

	private companion object {
		val UNITS =
			listOf(
				"GB" to DataSize.ofGigabytes(1).toBytes(),
				"MB" to DataSize.ofMegabytes(1).toBytes(),
				"KB" to DataSize.ofKilobytes(1).toBytes(),
			)
	}
}
