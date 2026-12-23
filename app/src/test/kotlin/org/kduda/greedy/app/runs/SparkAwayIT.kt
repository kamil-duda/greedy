package org.kduda.greedy.app.runs

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStore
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
import java.nio.file.Path

/** Searches while Spark cannot be reached. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DirtiesContext
class SparkAwayIT {
	@Autowired
	private lateinit var requests: RunRequests

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val owner by lazy { TestUsers.create(jdbc, "away") }

	/** What other tests left in the queue would take the only place. */
	@BeforeEach
	fun waitForOthers() {
		jdbc.update("update runs set status = 'CANCELLED' where status = 'QUEUED'")
		SparkStack.eventually(LONG) { SparkStack.single("select count(*) from runs where status = 'RUNNING'") == 0L } shouldBe
			true
	}

	private fun search(): RunId {
		val dataset = store.store(owner, "x.csv", "a,d\n1,y\n2,n\n".byteInputStream())
		return requests.submit(owner, dataset, Mode.DECISION_TABLE, Heuristic.M).id
	}

	private fun status(id: RunId) = runs.find(owner, id)?.status

	private fun becomes(
		id: RunId,
		status: RunStatus,
		seconds: Int,
	) = SparkStack.eventually(seconds) { status(id) == status }

	@Test
	fun `a stopped search ends soon and makes room for the next`() {
		val id = search()
		becomes(id, RunStatus.RUNNING, SOON) shouldBe true
		// by now it waits between two attempts
		Thread.sleep(PAUSE)

		requests.stop(owner, id)

		becomes(id, RunStatus.CANCELLED, SOON) shouldBe true
		becomes(search(), RunStatus.RUNNING, SOON) shouldBe true
	}

	@Test
	fun `a search gives up on Spark after the time that is set`() {
		val id = search()

		becomes(id, RunStatus.FAILED, 2 * SOON) shouldBe true

		runs.find(owner, id)?.errorCode shouldBe "internal"
	}

	companion object {
		private const val SOON = 15
		private const val LONG = 100
		private const val PAUSE = 5_000L

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
			registry.add("greedy.uploads.directory") { directory }
			registry.add("greedy.searches.at-once") { "1" }
			// nobody listens there
			registry.add("greedy.spark.connect-url") { "sc://localhost:1" }
			registry.add("greedy.spark.retry-for") { "PT10S" }
		}
	}
}
