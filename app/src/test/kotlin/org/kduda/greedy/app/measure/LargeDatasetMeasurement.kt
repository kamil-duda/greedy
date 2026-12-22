package org.kduda.greedy.app.measure

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.datasets.Ingestion
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.InputStream
import java.nio.file.Path
import kotlin.random.Random

/**
 * What a dataset of the largest size allowed costs in time, disk and write-ahead log, on the local stack's PostgreSQL
 * (`make db-up`). Only the task `measureStorage` runs it. Prints lines that start with `MEASURE`; the figures are in
 * `docs/operations.md`. Its own user and datasets are deleted at the end.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class LargeDatasetMeasurement {
	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var ingestion: Ingestion

	@Autowired
	private lateinit var deletion: DatasetDeletion

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	@Test
	fun `store, prepare, delete and store again`() {
		val owner = TestUsers.create(jdbc, "measure")
		sizes("before")
		try {
			val large = stored(owner, "4 GiB", LARGE)
			sizes("with the 4 GiB dataset")
			deleted(owner, large)
			sizes("after its deletion")
			jdbc.execute("vacuum dataset_rows")
			val second = stored(owner, "512 MiB", SECOND)
			sizes("with a 512 MiB dataset stored after it")
			deleted(owner, second)
		} finally {
			jdbc.queryForList("select id from datasets where owner_id = ?", Long::class.java, owner.value).forEach {
				deleted(owner, DatasetId(checkNotNull(it)))
			}
			jdbc.update("delete from users where id = ?", owner.value)
		}
	}

	private fun stored(
		owner: OwnerId,
		name: String,
		bytes: Long,
	): DatasetId {
		val id = store.create(owner, "$name.csv", bytes, null)
		measured("store $name") { store.storeOriginal(id, GeneratedCsv(bytes)) }
		measured("prepare $name") { ingestion.prepare(id) }
		val dataset = checkNotNull(store.find(owner, id))
		check(dataset.status == DatasetStatus.READY) { "${dataset.status} ${dataset.errorCode}" }
		println("MEASURE $name: ${dataset.sizeBytes} bytes, ${dataset.rowCount} rows")
		return id
	}

	private fun deleted(
		owner: OwnerId,
		id: DatasetId,
	) = measured("delete dataset ${id.value}") {
		deletion.request(owner, id)
		while (store.find(owner, id) != null) Thread.sleep(PAUSE)
	}

	private fun measured(
		what: String,
		action: () -> Unit,
	) {
		val wal = jdbc.queryForObject("select pg_current_wal_lsn()::text", String::class.java)
		val start = System.nanoTime()
		action()
		val seconds = (System.nanoTime() - start) / NANOS
		val written =
			jdbc.queryForObject("select pg_wal_lsn_diff(pg_current_wal_lsn(), ?::pg_lsn)::bigint", Long::class.java, wal)
		println("MEASURE $what: %.0f s, WAL %.2f GiB".format(seconds, written!! / GIB))
	}

	private fun sizes(whenMeasured: String) {
		val sizes =
			listOf(
				"rows" to "pg_table_size('dataset_rows')",
				"their index" to "pg_indexes_size('dataset_rows')",
				"originals" to "pg_total_relation_size('pg_largeobject')",
			).joinToString { (name, sql) ->
				"$name %.2f GiB".format(jdbc.queryForObject("select $sql", Long::class.java)!! / GIB)
			}
		println("MEASURE sizes $whenMeasured: $sizes")
	}

	/** About [size] bytes of CSV, whole rows: 20 columns with values of 3 to 6 letters. */
	private class GeneratedCsv(
		private val size: Long,
	) : InputStream() {
		private val random = Random(1)
		private val rows = Array(DISTINCT_ROWS) { row() }
		private var current = ((1 until COLUMNS).joinToString(",") { "c$it" } + ",d\n").toByteArray()
		private var position = 0
		private var given = 0L

		override fun read(): Int = if (advance()) current[position++].toInt() else -1

		override fun read(
			target: ByteArray,
			offset: Int,
			length: Int,
		): Int {
			var copied = 0
			while (copied < length && advance()) {
				val count = minOf(length - copied, current.size - position)
				current.copyInto(target, offset + copied, position, position + count)
				position += count
				copied += count
			}
			return if (copied == 0 && length > 0) -1 else copied
		}

		/** Moves to the next row when the current one is used up; false at the end. */
		private fun advance(): Boolean {
			if (position == current.size && given < size) {
				given += current.size
				current = rows[random.nextInt(DISTINCT_ROWS)]
				position = 0
			}
			return position < current.size
		}

		private fun row(): ByteArray =
			((1..COLUMNS).joinToString(",") { String(CharArray(random.nextInt(3, 7)) { 'a' + random.nextInt(6) }) } + "\n")
				.toByteArray()
	}

	private companion object {
		const val LARGE = 4L * 1024 * 1024 * 1024
		const val SECOND = 512L * 1024 * 1024
		const val GIB = 1024.0 * 1024 * 1024
		const val NANOS = 1e9
		const val PAUSE = 200L
		const val COLUMNS = 20
		const val DISTINCT_ROWS = 100_000

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("greedy.uploads.directory") { directory }
		}
	}
}
