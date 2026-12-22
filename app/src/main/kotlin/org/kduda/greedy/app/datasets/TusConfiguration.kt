package org.kduda.greedy.app.datasets

import me.desair.tus.server.TusFileUploadService
import me.desair.tus.server.upload.UploadStorageService
import me.desair.tus.server.upload.disk.DiskLockingService
import me.desair.tus.server.upload.disk.DiskStorageService
import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.GreedyProperties
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

/** Resumable uploads (tus 1.0) kept on the local disk, and the threads that store them afterwards. */
@Configuration
@EnableScheduling
@CoveredByIntegrationTests
class TusConfiguration(
	private val properties: GreedyProperties,
) {
	@Bean
	fun uploadStorage(): UploadStorageService = DiskStorageService(properties.uploads.directory.toString())

	/** Without the extensions the app has no use for: each would be one more way to make or finish an upload. */
	@Bean
	fun tus(storage: UploadStorageService): TusFileUploadService =
		TusFileUploadService()
			.withUploadUri(properties.uploads.uri)
			.withMaxUploadSize(properties.uploads.maxSize.toBytes())
			.withUploadExpirationPeriod(properties.uploads.expiration.toMillis())
			.withUploadStorageService(storage)
			.withUploadLockingService(DiskLockingService(properties.uploads.directory.toString()))
			.disableTusExtension("creation-with-upload")
			.disableTusExtension("concatenation")
			.disableTusExtension("cors")

	/**
	 * Not a default candidate, so it does not stand in for Spring's own executors. At shutdown running jobs are not
	 * interrupted: one that loses the database stays in its status, and the next start resumes it.
	 */
	@Bean(defaultCandidate = false)
	@Qualifier(STORAGE_EXECUTOR)
	fun storageExecutor(): ThreadPoolTaskExecutor =
		ThreadPoolTaskExecutor().apply {
			corePoolSize = properties.storage.workers
			setThreadNamePrefix("storage-")
			setWaitForTasksToCompleteOnShutdown(true)
			setAwaitTerminationSeconds(SHUTDOWN_SECONDS)
		}

	companion object {
		const val STORAGE_EXECUTOR = "storageExecutor"
		private const val SHUTDOWN_SECONDS = 20
	}
}
