package org.kduda.greedy.app.datasets

import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.collections.shouldContainOnly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.nio.file.Path

/** Resumable uploads over HTTP, from the first request to a dataset that is READY or refused. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(HandOverGate::class)
@DirtiesContext
class UploadProtocolIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jobs: StorageJobs

	@Autowired
	private lateinit var gate: HandOverGate

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val user by lazy { TestUsers.withPassword(jdbc, "tus") }
	private val owner by lazy { user.id }
	private val browser by lazy { Browser(port).signIn(user) }
	private val client by lazy { TusTestClient(browser) }

	@Test
	fun `a file sent in chunks becomes READY, its original unchanged (registry 16)`() {
		val csv = csv(5 * MIB)
		val path = client.created(csv.size.toLong(), "big.csv")

		client.upload(path, csv, MIB)

		val dataset = settled(path)
		dataset.status shouldBe DatasetStatus.READY
		dataset.rowCount shouldBe csv.count { it == '\n'.code.toByte() } - 1L
		dataset.sizeBytes shouldBe csv.size.toLong()
		store.openOriginal(owner, dataset.id)!!.use { it.readAllBytes().contentEquals(csv) } shouldBe true
	}

	@Test
	fun `a connection lost inside the last chunk is resumed, and the file is stored once`() {
		val csv = csv(2 * MIB)
		val path = client.created(csv.size.toLong(), "broken.csv")
		val before = gate.count
		val originals = originals()
		client.patch(path, 0, csv.copyOf(MIB)) shouldBe TusTestClient.NO_CONTENT

		client.breakOff(path, MIB.toLong(), MIB, csv.copyOfRange(MIB, MIB + MIB / 2))
		val offset = checkNotNull(client.offset(path)).toInt()
		(offset in MIB..(MIB + MIB / 2)) shouldBe true
		client.upload(path, csv, MIB, offset)

		val dataset = settled(path)
		dataset.status shouldBe DatasetStatus.READY
		gate.count shouldBe before + 1
		originals() shouldBe originals + 1
		store.openOriginal(owner, dataset.id)!!.use { it.readAllBytes().contentEquals(csv) } shouldBe true
	}

	@Test
	fun `a last chunk sent again while the file waits to be stored does not store it twice`() {
		val csv = csv(MIB)
		val path = client.created(csv.size.toLong(), "again.csv")
		val before = gate.count
		val originals = originals()
		gate.hold()
		try {
			client.patch(path, 0, csv) shouldBe TusTestClient.NO_CONTENT
			dataset(path).status shouldBe DatasetStatus.STORING

			client.patch(path, 0, csv) shouldBeIn listOf(TusTestClient.NOT_FOUND, CONFLICT)
			client.delete(path) shouldBe TusTestClient.NOT_FOUND
		} finally {
			gate.release()
		}

		settled(path).status shouldBe DatasetStatus.READY
		gate.count shouldBe before + 1
		originals() shouldBe originals + 1
	}

	@Test
	fun `an upload goes on however the client writes its method and its id`() {
		val csv = "a,d\n1,y\n".toByteArray()
		val lowerCase = client.created(csv.size.toLong(), "override.csv")
		client.overridden("patch", lowerCase, csv) shouldBe TusTestClient.NO_CONTENT
		settled(lowerCase).status shouldBe DatasetStatus.READY

		val path = client.created(csv.size.toLong(), "upper.csv")
		client.patch("/uploads/${uploadId(path).uppercase()}", 0, csv) shouldBe TusTestClient.NO_CONTENT
		settled(path).status shouldBe DatasetStatus.READY
	}

	@Test
	fun `an upload whose last chunk came while the database failed goes on by itself`() {
		val csv = "a,d\n1,y\n".toByteArray()
		val path = client.created(csv.size.toLong(), "away.csv")
		SparkStack.execute("revoke update on datasets from greedy_app")
		try {
			client.patch(path, 0, csv) shouldBe SERVER_ERROR
		} finally {
			SparkStack.execute("grant update on datasets to greedy_app")
		}
		// For the client the upload is complete: it sends nothing more
		client.offset(path) shouldBe csv.size.toLong()
		dataset(path).status shouldBe DatasetStatus.UPLOADING

		jobs.recheck()

		settled(path).status shouldBe DatasetStatus.READY
	}

	@Test
	fun `another owner's upload is not found`() {
		val csv = csv(100)
		val path = client.created(csv.size.toLong(), "mine.csv")
		val other = TestUsers.withPassword(jdbc, "tus-other")
		val intruder = TusTestClient(Browser(port).signIn(other))

		intruder.offset(path) shouldBe null
		intruder.patch(path, 0, csv) shouldBe TusTestClient.NOT_FOUND
		intruder.delete(path) shouldBe TusTestClient.NOT_FOUND

		store.find(other.id, dataset(path).id) shouldBe null
		client.offset(path) shouldBe 0
	}

	@Test
	fun `nobody uploads without a login`() {
		val stranger = TusTestClient(Browser(port))
		val path = client.created(100, "mine.csv")

		stranger.create(100, "x.csv").statusCode() shouldBe TusTestClient.UNAUTHORIZED
		stranger.patch(path, 0, csv(100)) shouldBe TusTestClient.UNAUTHORIZED
		stranger.delete(path) shouldBe TusTestClient.UNAUTHORIZED
		client.offset(path) shouldBe 0
	}

	@Test
	fun `an upload whose session ended goes on after the next login`() {
		val csv = csv(2 * MIB)
		val path = client.created(csv.size.toLong(), "long.csv")
		client.patch(path, 0, csv.copyOf(MIB)) shouldBe TusTestClient.NO_CONTENT

		browser.forgetSession()
		client.patch(path, MIB.toLong(), csv.copyOfRange(MIB, csv.size)) shouldBe TusTestClient.UNAUTHORIZED
		browser.signIn(user)

		client.offset(path) shouldBe MIB
		client.upload(path, csv, MIB, MIB)
		settled(path).status shouldBe DatasetStatus.READY
	}

	@Test
	fun `the answer to a new upload names the file it will be`() {
		val created = client.create(100, "x.csv")
		val path = created.headers().firstValue("Location").get()

		created.headers().firstValue("Greedy-File").get() shouldBe
			jdbc.queryForObject("select key::text from datasets where upload_id = ?", String::class.java, uploadId(path))
	}

	@Test
	fun `whoever goes on with an upload learns which file it is, and nobody else`() {
		val path = client.created(100, "again.csv")
		val other = TusTestClient(Browser(port).signIn(TestUsers.withPassword(jdbc, "tus-other")))

		client.fileOf(path) shouldBe
			jdbc.queryForObject("select key::text from datasets where upload_id = ?", String::class.java, uploadId(path))
		other.fileOf(path) shouldBe null
	}

	@Test
	fun `a file that has arrived and is being stored is still named, to its owner only`() {
		val path = client.created(100, "stored.csv")
		jdbc.update("update datasets set status = 'STORING' where upload_id = ?", uploadId(path))
		val key =
			jdbc.queryForObject(
				"select key::text from datasets where upload_id = ?",
				String::class.java,
				uploadId(path),
			)
		val other = TusTestClient(Browser(port).signIn(TestUsers.withPassword(jdbc, "tus-other")))

		client.fileOf(path) shouldBe key
		other.fileOf(path) shouldBe null
		jdbc.update("update datasets set status = 'DELETING' where upload_id = ?", uploadId(path))
		client.fileOf(path) shouldBe null
	}

	@Test
	fun `an upload over the limit is refused`() {
		val answer = client.create(MAX_MIB * MIB + 1L, "huge.csv")

		answer.statusCode() shouldBe TOO_LARGE
		answer.body() shouldBe "The file is too large. A file may take $MAX_MIB MB at most."
	}

	@Test
	fun `a bad header is refused with the first chunk, and the upload is gone`() {
		val start = "a,a,d\n1,".toByteArray()
		val path = client.created(MIB.toLong(), "names.csv")

		client.patch(path, 0, start)

		val dataset = dataset(path)
		dataset.status shouldBe DatasetStatus.FAILED
		dataset.errorCode shouldBe "duplicate-column-names"
		dataset.errorArgs shouldBe listOf("a")
		client.patch(path, start.size.toLong(), start) shouldBe TusTestClient.NOT_FOUND
	}

	@Test
	fun `a file of RSES is read as one, and refused with the first chunk when it does not begin like one`() {
		val tab = "TABLE x\nATTRIBUTES 2\n a numeric 0\n d symbolic\nOBJECTS 2\n 1 'yes, sir'\n 2 ?\n".toByteArray()
		val good = client.created(tab.size.toLong(), "good.tab")
		client.patch(good, 0, tab) shouldBe TusTestClient.NO_CONTENT
		val ready = settled(good)
		ready.status shouldBe DatasetStatus.READY
		ready.columns shouldBe listOf("a", "d")
		ready.columnDigits shouldBe listOf(0, null)
		ready.rowCount shouldBe 2

		val csv = "a,d\n1,y\n".toByteArray()
		val bad = client.created(MIB.toLong(), "renamed.tab")
		client.patch(bad, 0, csv)
		dataset(bad).errorCode shouldBe "not-rses"
		dataset(bad).errorArgs shouldBe listOf("1")
	}

	@Test
	fun `an upload of length 0 is refused at once`() {
		val dataset = dataset(client.created(0, "empty.csv"))

		dataset.status shouldBe DatasetStatus.FAILED
		dataset.errorCode shouldBe "empty-file"
	}

	@Test
	fun `an upload the client gives up leaves nothing`() {
		val path = client.created(MIB.toLong(), "given-up.csv")

		client.delete(path) shouldBe TusTestClient.NO_CONTENT

		jdbc.queryForObject(
			"select count(*) from datasets where upload_id = ?",
			Long::class.java,
			uploadId(path),
		) shouldBe 0
	}

	@Test
	fun `a name is kept as sent and never becomes a path (registry 17)`() {
		val names =
			listOf(
				"../../etc/passwd",
				"C:\\temp\\x.csv",
				"a\"b.csv",
				"a\r\nb.csv",
				"żółw.csv",
				"n".repeat(300),
				"nul\u0000.csv",
			)

		for (name in names) dataset(client.created(10, name)).name shouldBe name.replace("\u0000", "\uFFFD")
		dataset(client.created(10, null)).name shouldBe "upload"

		Files.list(directory).use { entries -> entries.map { it.fileName.toString() }.toList() } shouldContainOnly
			listOf("uploads", "locks")
		Files.list(directory.resolve("uploads")).use { uploads ->
			uploads.allMatch { it.fileName.toString().matches(Regex("[0-9a-f-]{36}")) } shouldBe true
		}
	}

	private fun uploadId(path: String) = path.substringAfterLast('/')

	private fun dataset(path: String): Dataset {
		val id = jdbc.queryForObject("select id from datasets where upload_id = ?", Long::class.java, uploadId(path))
		return checkNotNull(store.find(owner, DatasetId(checkNotNull(id))))
	}

	/** The dataset once the background is done with it. */
	private fun settled(path: String): Dataset {
		repeat(ATTEMPTS) {
			val dataset = dataset(path)
			if (dataset.status in listOf(DatasetStatus.READY, DatasetStatus.FAILED)) return dataset
			Thread.sleep(PAUSE)
		}
		error("still ${dataset(path).status}")
	}

	/** The large objects the app has written. */
	private fun originals(): Long =
		TestStack.superuser().use { connection ->
			connection.createStatement().use { statement ->
				statement
					.executeQuery("select count(*) from pg_largeobject_metadata where lomowner = 'greedy_app'::regrole")
					.use {
						it.next()
						it.getLong(1)
					}
			}
		}

	private fun csv(size: Int): ByteArray = ("a,d\n" + "0123456789abcde,y\n".repeat(size / 18)).toByteArray()

	companion object {
		private const val MIB = 1024 * 1024
		private const val MAX_MIB = 8
		private const val CONFLICT = 409
		private const val TOO_LARGE = 413
		private const val SERVER_ERROR = 500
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
			registry.add("greedy.uploads.max-size") { "${MAX_MIB}MB" }
		}
	}
}
