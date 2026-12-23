package org.kduda.greedy.app.runs

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.StartupRecovery
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetProgress
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.datasets.Ingestion
import org.kduda.greedy.app.datasets.UploadExpiry
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.convention.TestBean
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Which search starts when, with the queue in PostgreSQL and a gate instead of Spark. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DirtiesContext
class RunQueueIT {
	@Suppress("UnusedPrivateProperty")
	@TestBean
	private lateinit var sparkSessions: SparkSessions

	@Suppress("UnusedPrivateProperty")
	@TestBean
	private lateinit var storedInduction: StoredInduction

	@Autowired
	private lateinit var requests: RunRequests

	@Autowired
	private lateinit var queue: RunQueue

	@Autowired
	private lateinit var recovery: StartupRecovery

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var datasets: DatasetProgress

	@Autowired
	private lateinit var ingestion: Ingestion

	@Autowired
	private lateinit var expiry: UploadExpiry

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val ewa by lazy { TestUsers.create(jdbc, "queue-a") }
	private val jan by lazy { TestUsers.create(jdbc, "queue-b") }

	/** Before a test too: this app has started what other tests left in the queue. */
	@BeforeEach
	@AfterEach
	fun drain() {
		jdbc.update("update runs set status = 'CANCELLED' where status = 'QUEUED'")
		SparkStack.eventually(WAIT_SECONDS) {
			started.forEach(::open)
			single("select count(*) from runs where status = 'RUNNING'") == 0L
		} shouldBe true
		started.clear()
	}

	private fun single(sql: String): Long = jdbc.queryForObject(sql, Long::class.java)!!

	private fun ready(owner: OwnerId) = store.store(owner, "x.csv", CSV.byteInputStream())

	/** A file whose upload is still under way. */
	private fun arriving(owner: OwnerId) = store.create(owner, "x.csv", CSV.length.toLong(), "upload-${System.nanoTime()}")

	private fun search(
		owner: OwnerId,
		dataset: DatasetId,
	) = requests.submit(owner, dataset, Mode.DECISION_TABLE, Heuristic.M).id

	private fun status(id: RunId): String? =
		jdbc.queryForList("select status from runs where id = ?", String::class.java, id.value).singleOrNull()

	private fun startedSoon(ids: List<RunId>) {
		SparkStack.eventually(WAIT_SECONDS) { started.size >= ids.size }
		started.toList() shouldContainExactlyInAnyOrder ids.map { it.value }
	}

	@Test
	fun `whoever has fewer searches going is next, however many the other has waiting`() {
		val file = ready(ewa)
		val (a1, a2, a3) = List(3) { search(ewa, file) }
		val a4 = search(ewa, file)
		val b1 = search(jan, ready(jan))
		startedSoon(listOf(a1, a2))

		open(a1.value)

		startedSoon(listOf(a1, a2, b1))
		// both have one going: Ewa's started longer ago, so she is next, though Jan asks first
		val b2 = search(jan, ready(jan))
		open(b1.value)
		startedSoon(listOf(a1, a2, b1, b2))
		open(b2.value)
		startedSoon(listOf(a1, a2, b1, b2, a3))
		status(a4) shouldBe "QUEUED"
	}

	@Test
	fun `a search waits for its file without holding up others, and starts when the file is ready`() {
		val file = arriving(ewa)
		val early = search(ewa, file)
		val other = search(ewa, ready(ewa))
		startedSoon(listOf(other))
		status(early) shouldBe "QUEUED"

		datasets.uploaded(file)
		store.storeOriginal(file, CSV.byteInputStream())
		ingestion.prepare(file)

		startedSoon(listOf(other, early))
		open(early.value)
		SparkStack.eventually(WAIT_SECONDS) { status(early) == "SUCCEEDED" } shouldBe true
	}

	@Test
	fun `a refused file calls its searches off, with its reason`() {
		val file = arriving(ewa)
		val waiting = search(ewa, file)

		datasets.failed(file, "duplicate-column-names", listOf("a")) shouldBe true

		status(waiting) shouldBe "CANCELLED"
		jdbc.queryForObject("select error_code from runs where id = ?", String::class.java, waiting.value) shouldBe
			"duplicate-column-names"
		shouldThrow<NotReady> { search(ewa, file) }
	}

	@Test
	fun `a file given up or expired takes its searches along`() {
		val givenUp = arriving(ewa)
		val first = search(ewa, givenUp)
		datasets.deleteUploading(givenUp) shouldBe true
		status(first) shouldBe null
		store.find(ewa, givenUp) shouldBe null

		// tus knows nothing of this upload, as after it has expired
		val expired = arriving(ewa)
		val second = search(ewa, expired)
		expiry.expire()
		status(second) shouldBe null
		store.find(ewa, expired) shouldBe null
	}

	@Test
	fun `no search stays waiting for a file that is refused at the same moment`() {
		repeat(30) {
			val file = arriving(ewa)
			val refusal = thread { datasets.failed(file, "empty-file", emptyList()) }
			val search = runCatching { search(ewa, file) }
			refusal.join()

			search.onSuccess { status(it) shouldBe "CANCELLED" }
			search.onFailure { it::class shouldBe NotReady::class }
		}
	}

	@Test
	fun `five may wait, for others and for the user's own files`() {
		val file = arriving(ewa)
		repeat(5) { search(ewa, file) }

		shouldThrow<LimitReached> { search(ewa, ready(ewa)) }.limit shouldBe Limit.WAITING_SEARCHES
		startedSoon(emptyList())

		startedSoon(listOf(search(jan, ready(jan))))
	}

	@Test
	fun `nobody searches in another user's file, nor in one that is being deleted`() {
		val file = ready(ewa)
		shouldThrow<NotFound> { search(jan, file) }

		jdbc.update("update datasets set status = 'DELETING' where id = ?", file.value)
		shouldThrow<NotFound> { search(ewa, file) }
		single("select count(*) from runs where dataset_id = ${file.value}") shouldBe 0
	}

	@Test
	fun `after a restart what waited starts, and what was going has failed`() {
		val file = ready(ewa)
		val waiting = inserted(file, "QUEUED")
		val going = inserted(file, "RUNNING")
		val session = SparkSessionsSeen.released

		recovery.afterSingletonsInstantiated()

		status(going) shouldBe "FAILED"
		jdbc.queryForObject("select error_code from runs where id = ?", String::class.java, going.value) shouldBe
			"interrupted"
		session.toList() shouldContainExactly listOf(going.value)
		startedSoon(listOf(waiting))
	}

	@Test
	fun `a run that is going stays so when the queue looks for those left behind`() {
		val going = search(ewa, ready(ewa))
		startedSoon(listOf(going))

		queue.recheck()

		status(going) shouldBe "RUNNING"
		SparkSessionsSeen.released
			.toList()
			.filter { it == going.value }
			.shouldBeEmpty()
	}

	@Test
	fun `a search that waits is stopped at once, one that is going at its next step`() {
		val file = ready(ewa)
		val going = search(ewa, file)
		val other = search(ewa, file)
		val waiting = search(ewa, file)
		startedSoon(listOf(going, other))

		requests.stop(ewa, waiting)
		status(waiting) shouldBe "CANCELLED"
		shouldThrow<NotFound> { requests.stop(jan, going) }
		requests.stop(ewa, going)
		open(going.value)
		open(other.value)

		SparkStack.eventually(WAIT_SECONDS) { status(going) == "CANCELLED" && status(other) == "SUCCEEDED" } shouldBe true
		requests.stop(ewa, other)
		status(other) shouldBe "SUCCEEDED"
	}

	private fun inserted(
		dataset: DatasetId,
		status: String,
	) = RunId(
		jdbc.queryForObject(
			"insert into runs (owner_id, dataset_id, heuristic, mode, status) values (?, ?, 'm', 'dt', ?) returning id",
			Long::class.java,
			ewa.value,
			dataset.value,
			status,
		)!!,
	)

	/** The runs whose sessions another process had left. */
	private object SparkSessionsSeen {
		val released = CopyOnWriteArrayList<Long>()
	}

	companion object {
		private const val CSV = "a,d\n1,y\n2,n\n"
		private const val WAIT_SECONDS = 15

		private val started = CopyOnWriteArrayList<Long>()
		private val gates = ConcurrentHashMap<Long, CountDownLatch>()

		private fun gate(id: Long) = gates.computeIfAbsent(id) { CountDownLatch(1) }

		private fun open(id: Long) = gate(id).countDown()

		@JvmStatic
		fun sparkSessions(): SparkSessions =
			mockk(relaxed = true) {
				every { release(any()) } answers { SparkSessionsSeen.released.add(firstArg<Run>().id.value) }
			}

		@JvmStatic
		fun storedInduction(): StoredInduction =
			mockk {
				every { induce(any(), any(), any(), any(), any()) } answers {
					val id = secondArg<Run>().id.value
					started += id
					gate(id).await(WAIT_SECONDS.toLong(), TimeUnit.SECONDS)
					emptyList()
				}
			}

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
			registry.add("greedy.uploads.directory") { directory }
			registry.add("greedy.searches.at-once") { "2" }
		}
	}
}
