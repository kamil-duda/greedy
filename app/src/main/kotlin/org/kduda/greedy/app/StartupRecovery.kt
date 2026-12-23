package org.kduda.greedy.app

import org.kduda.greedy.app.accounts.AccountDeletion
import org.kduda.greedy.app.accounts.FirstAdmin
import org.kduda.greedy.app.datasets.StorageJobs
import org.kduda.greedy.app.runs.RunQueue
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.stereotype.Component

/**
 * Makes sure somebody can sign in, and takes up what the previous process left unfinished. Once every bean exists and
 * before the server accepts requests: from then on, an unfinished run or dataset may be this process's own.
 */
@Component
class StartupRecovery(
	private val firstAdmin: FirstAdmin,
	private val queue: RunQueue,
	private val jobs: StorageJobs,
	private val accounts: AccountDeletion,
) : SmartInitializingSingleton {
	/** Runs first, because the deletion of a dataset waits for its run, and that of an account for its datasets. */
	override fun afterSingletonsInstantiated() {
		firstAdmin.ensure()
		queue.recheck()
		jobs.recover()
		accounts.recheck()
	}
}
