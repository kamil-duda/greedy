package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.postgresql.PGConnection
import org.postgresql.largeobject.LargeObjectManager
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.io.FilterInputStream
import java.io.InputStream
import java.sql.Connection
import java.sql.SQLException
import javax.sql.DataSource

/** PostgreSQL large objects, which hold the uploaded files as received. Contents pass through in chunks. */
@Component
@CoveredByIntegrationTests
class LargeObjects(
	private val jdbc: JdbcTemplate,
	private val dataSource: DataSource,
) {
	data class Stored(
		val oid: Long,
		val sizeBytes: Long,
	)

	/** Writes [input] to its end into a new large object, in the transaction of the caller. */
	fun create(input: InputStream): Stored =
		checkNotNull(
			jdbc.execute(
				ConnectionCallback { connection ->
					val objects = connection.unwrap(PGConnection::class.java).largeObjectAPI
					val oid = objects.createLO(LargeObjectManager.READWRITE)
					val size = objects.open(oid, LargeObjectManager.WRITE).use { copy(input) { b, n -> it.write(b, 0, n) } }
					Stored(oid, size)
				},
			),
		)

	/**
	 * The contents of large object [oid], read on a connection of its own in a read-only transaction; closing the
	 * stream ends both.
	 */
	fun open(oid: Long): InputStream {
		val connection = dataSource.connection
		return try {
			connection.autoCommit = false
			connection.isReadOnly = true
			val objects = connection.unwrap(PGConnection::class.java).largeObjectAPI
			ConnectionStream(objects.open(oid, LargeObjectManager.READ).getInputStream(CHUNK, Long.MAX_VALUE), connection)
		} catch (e: SQLException) {
			release(connection)
			throw e
		}
	}

	private inline fun copy(
		input: InputStream,
		write: (ByteArray, Int) -> Unit,
	): Long {
		val buffer = ByteArray(CHUNK)
		var size = 0L
		while (true) {
			val count = input.readNBytes(buffer, 0, CHUNK)
			if (count == 0) return size
			write(buffer, count)
			size += count
		}
	}

	@CoveredByIntegrationTests
	private class ConnectionStream(
		input: InputStream,
		private val connection: Connection,
	) : FilterInputStream(input) {
		private var open = true

		override fun close() {
			if (!open) return
			open = false
			release(connection)
		}
	}

	private companion object {
		const val CHUNK = 1024 * 1024

		/** Ends the read-only transaction, which closes the large object, and gives the connection back to the pool. */
		fun release(connection: Connection) =
			connection.use {
				it.rollback()
				it.isReadOnly = false
				it.autoCommit = true
			}
	}
}
