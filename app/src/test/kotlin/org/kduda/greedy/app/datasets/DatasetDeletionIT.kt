package org.kduda.greedy.app.datasets

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Path

/** Datasets deleted in the background, with everything that belongs to them and nothing that does not. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class DatasetDeletionIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var deletion: DatasetDeletion

	@Autowired
	private lateinit var content: DeletionRepository

	@Autowired
	private lateinit var jobs: StorageJobs

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val user by lazy { TestUsers.withPassword(jdbc, "deletion") }
	private val owner by lazy { user.id }

	@Test
	fun `everything of a dataset goes, and nothing of another owner's`() {
		val id = stored(owner, 250_000)
		val runs = listOf(run(owner, id, "SUCCEEDED"), run(owner, id, "FAILED"))
		val other = TestUsers.create(jdbc, "deletion-other")
		val kept = stored(other, 1000)
		val keptRun = run(other, kept, "SUCCEEDED")
		val oid = single("select original_oid from datasets where id = ${id.value}")

		deletion.request(other, id) shouldBe false
		store.find(owner, id)?.status shouldBe DatasetStatus.READY
		deletion.request(owner, id) shouldBe true

		gone(id)
		for (run in runs) {
			single("select count(*) from rules where run_id = $run") shouldBe 0
			single("select count(*) from run_statistics where run_id = $run") shouldBe 0
			single("select count(*) from runs where id = $run") shouldBe 0
		}
		rows(id) shouldBe 0
		single("select count(*) from pg_largeobject_metadata where oid = $oid") shouldBe 0
		store.find(other, kept)?.status shouldBe DatasetStatus.READY
		rows(kept) shouldBe 1000
		single("select count(*) from rules where run_id = $keptRun") shouldBe 1
		store.openOriginal(other, kept)!!.use { it.readAllBytes().size.toLong() } shouldBe
			store.find(other, kept)?.sizeBytes
	}

	@Test
	fun `a deletion cut short goes on at the next start`() {
		val id = stored(owner, 5000)
		jdbc.update("update datasets set status = 'DELETING' where id = ?", id.value)
		content.deleteRows(id, 1, 1001)
		content.deleteRows(id, 1001, 2001)
		rows(id) shouldBe 3000

		jobs.recover()

		gone(id)
		rows(id) shouldBe 0
	}

	@Test
	fun `a deletion waits for the run that is going, and cancels the one that waits`() {
		val id = stored(owner, 10)
		val queued = run(owner, id, "QUEUED")
		val running = run(owner, id, "RUNNING")

		deletion.request(owner, id) shouldBe true
		repeat(ATTEMPTS) { if (status(queued) != "CANCELLED") Thread.sleep(PAUSE) }

		status(queued) shouldBe "CANCELLED"
		status(running) shouldBe "RUNNING"
		rows(id) shouldBe 10
		store.openOriginal(owner, id) shouldBe null

		jdbc.update("update runs set status = 'FAILED' where id = ?", running)
		jobs.submit(id)

		gone(id)
	}

	@Test
	fun `deleting a dataset that is still uploading ends the upload`() {
		val client = TusTestClient(Browser(port).signIn(user))
		val path = client.created(1000, "partial.csv")
		client.patch(path, 0, "a,d\n1,y\n".toByteArray())
		val uploadId = path.substringAfterLast('/')
		val id = DatasetId(jdbc.queryForObject("select id from datasets where upload_id = ?", Long::class.java, uploadId)!!)

		deletion.request(owner, id) shouldBe true

		gone(id)
		client.offset(path) shouldBe null
	}

	private fun stored(
		owner: OwnerId,
		count: Int,
	): DatasetId = store.store(owner, "data.csv", ("a,d\n" + "1,y\n".repeat(count)).byteInputStream())

	/** A run in [status] with one rule and its statistics. */
	private fun run(
		owner: OwnerId,
		dataset: DatasetId,
		status: String,
	): Long =
		TestStack.superuser().use { connection ->
			connection.createStatement().use { statement ->
				val run =
					statement
						.executeQuery(
							"insert into runs (owner_id, dataset_id, heuristic, mode, status) " +
								"values (${owner.value}, ${dataset.value}, 'm', 'dt', '$status') returning id",
						).use {
							it.next()
							it.getLong(1)
						}
				statement.execute("insert into rules values ($run, ${owner.value}, 1, '{0}', '{1}', 'y', 1, 1)")
				statement.execute("insert into run_statistics values ($run, ${owner.value}, 1, 1, 1, 1, 1, 1, 1, 1)")
				run
			}
		}

	private fun rows(id: DatasetId) = single("select count(*) from dataset_rows where dataset_id = ${id.value}")

	private fun status(run: Long) = jdbc.queryForObject("select status from runs where id = ?", String::class.java, run)

	private fun single(sql: String): Long =
		TestStack.superuser().use { connection ->
			connection.createStatement().use { statement ->
				statement.executeQuery(sql).use {
					it.next()
					it.getLong(1)
				}
			}
		}

	private fun gone(id: DatasetId) {
		repeat(ATTEMPTS) { if (store.find(owner, id) != null) Thread.sleep(PAUSE) }
		store.find(owner, id) shouldBe null
	}

	companion object {
		private const val ATTEMPTS = 300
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
