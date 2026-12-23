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
	) {
		/** In how many parts, so parallel connections, a dataset of [sizeBytes] is read. */
		fun readPartitions(sizeBytes: Long): Int =
			Math.ceilDiv(sizeBytes, bytesPerReadPartition.toBytes()).coerceIn(1, maxReadPartitions.toLong()).toInt()

		/** Without the password. */
		override fun toString(): String =
			"Spark(connectUrl=$connectUrl, jdbcUrl=$jdbcUrl, jdbcUser=$jdbcUser, jdbcPassword=***, fetchSize=$fetchSize, " +
				"bytesPerReadPartition=$bytesPerReadPartition, maxReadPartitions=$maxReadPartitions, " +
				"writePartitions=$writePartitions, writeBatchSize=$writeBatchSize)"
	}

	/** Resumable uploads: their parts on disk until the upload completes. */
	data class Uploads(
		val directory: Path = Path.of(System.getProperty("java.io.tmpdir"), "greedy", "uploads"),
		val uri: String = "/uploads",
		val maxSize: DataSize = DataSize.ofGigabytes(MAX_UPLOAD_GIGABYTES),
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

	private companion object {
		const val READ_PARTITION_MEGABYTES = 128L
		const val MAX_UPLOAD_GIGABYTES = 4L
		const val UPLOAD_EXPIRATION_HOURS = 24L
	}
}
