package org.kduda.greedy.app.domain

import org.springframework.stereotype.Component
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Makes what one user may do only so often go one at a time: counting and adding belong together. In memory, which is
 * enough while one process runs the app. Two users may share a lock and wait for one another.
 */
@Component
class OwnerLocks {
	private val locks = Array(LOCKS) { ReentrantLock() }

	fun <T> withLock(
		owner: OwnerId,
		action: () -> T,
	): T = locks[Math.floorMod(owner.value, LOCKS)].withLock(action)

	private companion object {
		const val LOCKS = 64
	}
}
