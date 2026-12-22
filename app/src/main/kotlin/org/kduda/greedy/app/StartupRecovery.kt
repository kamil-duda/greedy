package org.kduda.greedy.app

import org.kduda.greedy.app.datasets.StorageJobs
import org.kduda.greedy.app.runs.RunExecutor
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.stereotype.Component

/**
 * Takes up what the previous process left unfinished. Once every bean exists and before the server accepts requests:
 * from then on, an unfinished run or dataset may be this process's own.
 */
@Component
class StartupRecovery(
	private val runs: RunExecutor,
	private val jobs: StorageJobs,
) : SmartInitializingSingleton {
	/** Runs first, because the deletion of a dataset waits for its run. */
	override fun afterSingletonsInstantiated() {
		runs.recover()
		jobs.recover()
	}
}
