package org.kduda.greedy.app.datasets

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import me.desair.tus.server.upload.UploadId
import me.desair.tus.server.upload.UploadInfo
import me.desair.tus.server.upload.UploadStorageService
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.config.ScheduledTaskHolder
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.writeText

/** What the app does at its start with datasets the previous process left on their way, and with abandoned uploads. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DirtiesContext
class StorageRecoveryIT {
	@Autowired
	private lateinit var scheduled: ScheduledTaskHolder

	@Autowired
	private lateinit var jobs: StorageJobs

	@Autowired
	private lateinit var expiry: UploadExpiry

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var storage: UploadStorageService

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val owner by lazy { TestUsers.create(jdbc, "recovery") }

	@Test
	fun `a file that was waiting to be stored is stored, one whose bytes are gone has failed`() {
		val complete = dataset("STORING", upload(CSV, CSV.length))
		val lost = dataset("STORING", "11111111-2222-3333-4444-555555555555")

		jobs.recover()

		settled(complete).rowCount shouldBe 2
		settled(lost).errorCode shouldBe "upload-lost"
	}

	@Test
	fun `a file stored but not prepared is prepared`() {
		val id = store.create(owner, "stored.csv", 0, null)
		store.storeOriginal(id, CSV.byteInputStream())

		jobs.recover()

		settled(id).rowCount shouldBe 2
	}

	@Test
	fun `an upload whose last byte came just before the stop goes on, an unfinished one waits for its client`() {
		val complete = dataset("UPLOADING", upload(CSV, CSV.length))
		val unfinished = dataset("UPLOADING", upload("a,d\n", CSV.length))

		jobs.recover()

		settled(complete).status shouldBe DatasetStatus.READY
		store.find(owner, unfinished)?.status shouldBe DatasetStatus.UPLOADING
	}

	@Test
	fun `unfinished work is looked for regularly, not only at the start`() {
		scheduled.scheduledTasks.map { it.task.toString() } shouldContain "${StorageJobs::class.java.name}.recheck"
	}

	@Test
	fun `a file handed over twice is stored and prepared once`() {
		val rows = 1_000_000
		val large = "a,d\n" + "0123456789abcdef,y\n".repeat(rows)
		val id = dataset("STORING", upload(large, large.length))

		jobs.recover()
		SparkStack.eventually(WAIT_SECONDS) { store.find(owner, id)?.status == DatasetStatus.PREPARING } shouldBe true
		jobs.submit(id)

		settled(id).rowCount shouldBe rows.toLong()
	}

	@Test
	fun `the parts of a file that was stored just before the stop go with the next clean-up`() {
		val upload = upload(CSV, CSV.length)
		val stored = dataset("STORING", upload)
		store.storeOriginal(stored, CSV.byteInputStream())
		val waiting = upload(CSV, CSV.length)
		dataset("STORING", waiting)

		expiry.expire()

		storage.getUploadInfo(UploadId(upload)) shouldBe null
		storage.getUploadInfo(UploadId(waiting))?.length shouldBe CSV.length.toLong()
	}

	@Test
	fun `a file that PostgreSQL refuses has failed and leaves no parts`() {
		val upload = upload(CSV, CSV.length)
		val id = dataset("STORING", upload)

		SparkStack.execute("revoke execute on function lo_creat(integer) from public")
		try {
			jobs.recover()
			settled(id).errorCode shouldBe "internal"
		} finally {
			SparkStack.execute("grant execute on function lo_creat(integer) to public")
		}

		SparkStack.eventually(WAIT_SECONDS) { storage.getUploadInfo(UploadId(upload)) == null } shouldBe true
	}

	@Test
	fun `an abandoned upload is removed with its dataset once it has expired`() {
		val old = upload("a,d\n", CSV.length)
		storage.update(storage.getUploadInfo(UploadId(old)).apply { expirationTimestamp = 1L })
		val expired = dataset("UPLOADING", old)
		val running = dataset("UPLOADING", upload("a,d\n", CSV.length))

		expiry.expire()

		store.find(owner, expired) shouldBe null
		store.find(owner, running)?.status shouldBe DatasetStatus.UPLOADING
		storage.getUploadInfo(UploadId(old)) shouldBe null
	}

	@Test
	fun `an upload whose state cannot be read any more goes once it is old, and does not stop the clean-up`() {
		val fresh = upload("a,d\n", CSV.length)
		val freshDataset = dataset("UPLOADING", fresh)
		val old = upload("a,d\n", CSV.length)
		val oldDataset = dataset("UPLOADING", old)
		val withoutState = upload("a,d\n", CSV.length)
		val finished = upload(CSV, CSV.length)
		for (id in listOf(fresh, old)) parts(id).resolve("info").writeText("not what tus wrote")
		parts(withoutState).resolve("info").deleteExisting()
		for (id in listOf(old, withoutState)) age(parts(id))

		expiry.expire()

		parts(fresh).exists() shouldBe true
		store.find(owner, freshDataset)?.status shouldBe DatasetStatus.UPLOADING
		parts(old).exists() shouldBe false
		store.find(owner, oldDataset) shouldBe null
		parts(withoutState).exists() shouldBe false
		parts(finished).exists() shouldBe false
	}

	@Test
	fun `a dataset whose upload cannot be read can still be deleted`() {
		val upload = upload("a,d\n", CSV.length)
		val id = dataset("DELETING", upload)
		parts(upload).resolve("info").writeText("not what tus wrote")

		jobs.submit(id)

		SparkStack.eventually(WAIT_SECONDS) { store.find(owner, id) == null } shouldBe true
		parts(upload).exists() shouldBe false
	}

	private fun parts(uploadId: String): Path = directory.resolve("uploads").resolve(uploadId)

	/** Sets the files in [directory], and itself, back to before the time an upload may take. */
	private fun age(directory: Path) {
		val before = FileTime.from(Instant.now().minus(2, ChronoUnit.DAYS))
		directory.listDirectoryEntries().forEach { it.setLastModifiedTime(before) }
		directory.setLastModifiedTime(before)
	}

	/** An upload of [length] bytes of which [content] has arrived; returns its id. */
	private fun upload(
		content: String,
		length: Int,
	): String {
		val info = storage.create(UploadInfo().apply { this.length = length.toLong() }, "${owner.value}")
		storage.append(info, content.byteInputStream())
		return info.id.toString()
	}

	private fun dataset(
		status: String,
		uploadId: String,
	): DatasetId =
		store.create(owner, "recovered.csv", 0, uploadId).also {
			jdbc.update("update datasets set status = ? where id = ?", status, it.value)
		}

	private fun settled(id: DatasetId): Dataset {
		repeat(ATTEMPTS) {
			val dataset = checkNotNull(store.find(owner, id))
			if (dataset.status in listOf(DatasetStatus.READY, DatasetStatus.FAILED)) return dataset
			Thread.sleep(PAUSE)
		}
		error("still ${store.find(owner, id)?.status}")
	}

	companion object {
		private const val CSV = "a,d\n1,y\n2,n\n"
		private const val ATTEMPTS = 300
		private const val WAIT_SECONDS = 30
		private const val PAUSE = 100L

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
			registry.add("greedy.uploads.directory") { directory }
		}
	}
}
