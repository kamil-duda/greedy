package org.kduda.greedy.app

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.util.unit.DataSize
import java.nio.file.Path
import java.time.Duration

/** The app's own settings (`greedy.*` in `application.yml`, mostly from the environment). */
@ConfigurationProperties("greedy")
data class GreedyProperties(
	val spark: Spark = Spark(),
	val uploads: Uploads = Uploads(),
	val storage: Storage = Storage(),
	val searches: Searches = Searches(),
	val limits: Limits = Limits(),
	val downloads: Downloads = Downloads(),
	val accounts: Accounts = Accounts(),
	val web: Web = Web(),
) {
	/**
	 * Spark: the Connect server the app sends its plans to, and the database as Spark's executors reach it, as the
	 * role `greedy_spark`.
	 */
	data class Spark(
		val connectUrl: String = "sc://localhost:15002",
		val jdbcUrl: String = "jdbc:postgresql://postgres:5432/greedy",
		val jdbcUser: String = "greedy_spark",
		val jdbcPassword: String = "",
		/** Rows per round trip when an executor reads `dataset_rows`. */
		val fetchSize: Int = 10_000,
		/** About this much of a dataset's original per read partition, up to [maxReadPartitions]. */
		val bytesPerReadPartition: DataSize = DataSize.ofMegabytes(READ_PARTITION_MEGABYTES),
		val maxReadPartitions: Int = 32,
		/** Partitions, so parallel connections, that write a run's rules. */
		val writePartitions: Int = 4,
		val writeBatchSize: Int = 10_000,
		/** For about this long a search tries to reach Spark again before it fails. */
		val retryFor: Duration = Duration.ofMinutes(1),
	) {
		/** In how many parts, so parallel connections, a dataset of [sizeBytes] is read. */
		fun readPartitions(sizeBytes: Long): Int =
			Math.ceilDiv(sizeBytes, bytesPerReadPartition.toBytes()).coerceIn(1, maxReadPartitions.toLong()).toInt()

		/** Without the password. */
		override fun toString(): String =
			"Spark(connectUrl=$connectUrl, jdbcUrl=$jdbcUrl, jdbcUser=$jdbcUser, jdbcPassword=***, fetchSize=$fetchSize, " +
				"bytesPerReadPartition=$bytesPerReadPartition, maxReadPartitions=$maxReadPartitions, " +
				"writePartitions=$writePartitions, writeBatchSize=$writeBatchSize, retryFor=$retryFor)"
	}

	/** Resumable uploads: their parts on disk until the upload completes. */
	data class Uploads(
		val directory: Path = Path.of(System.getProperty("java.io.tmpdir"), "greedy", "uploads"),
		val maxSize: DataSize = DataSize.ofGigabytes(MAX_UPLOAD_GIGABYTES),
		/** How much of a file the browser sends in one request. */
		val chunkSize: DataSize = DataSize.ofMegabytes(CHUNK_MEGABYTES),
		/** An upload not completed within this time is removed with its parts. */
		val expiration: Duration = Duration.ofHours(UPLOAD_EXPIRATION_HOURS),
		/** The most a header row may take. */
		val headerLimit: DataSize = DataSize.ofMegabytes(1),
	)

	/** Background storage work: storing completed uploads and deleting datasets. */
	data class Storage(
		val workers: Int = 2,
		val deleteBatchRows: Int = 100_000,
	)

	/** Searches for rules. */
	data class Searches(
		/** For all users together: each takes Spark's whole attention for a while. With 0 none starts. */
		val atOnce: Int = 2,
	)

	/** What one user may have at a time. */
	data class Limits(
		val filesPerUser: Int = 100,
		/** The files as uploaded; stored and prepared they take about four times as much. */
		val storagePerUser: DataSize = DataSize.ofGigabytes(STORAGE_GIGABYTES),
		/** Searches that have not started yet. */
		val waitingSearchesPerUser: Int = 5,
	)

	/** Downloads at the same time. Each holds a database connection until its client has read it all. */
	data class Downloads(
		val atOnce: Int = 5,
		val perUser: Int = 2,
	)

	/** Who may sign in, and how. */
	data class Accounts(
		/** The admin a new installation starts with. */
		val adminUsername: String = DEFAULT_ADMIN,
		val adminPassword: String = DEFAULT_ADMIN,
		val minPasswordLength: Int = 12,
		/** From this many wrong passwords in a row on, the account is locked: for [lock], then twice as long each time. */
		val lockAfter: Int = 5,
		val lock: Duration = Duration.ofMinutes(1),
		val maxLock: Duration = Duration.ofMinutes(MAX_LOCK_MINUTES),
	) {
		/** Without the password. */
		override fun toString(): String =
			"Accounts(adminUsername=$adminUsername, adminPassword=***, minPasswordLength=$minPasswordLength, " +
				"lockAfter=$lockAfter, lock=$lock, maxLock=$maxLock)"

		companion object {
			/** Name and password of the first admin unless the settings say otherwise; the password is only for the start. */
			const val DEFAULT_ADMIN = "admin"
			private const val MAX_LOCK_MINUTES = 15L
		}
	}

	/** The app as a web site. */
	data class Web(
		/** The host names in the app's address; a request under any other name is refused. */
		val allowedHosts: Set<String> = setOf("localhost", "127.0.0.1", "[::1]"),
		/** Of people signed in and of strangers together. A stranger's takes less than a kilobyte, and 4 at most. */
		val maxSessions: Int = 50_000,
	)

	private companion object {
		const val READ_PARTITION_MEGABYTES = 128L
		const val MAX_UPLOAD_GIGABYTES = 4L
		const val CHUNK_MEGABYTES = 32L
		const val STORAGE_GIGABYTES = 10L
		const val UPLOAD_EXPIRATION_HOURS = 24L
	}
}
