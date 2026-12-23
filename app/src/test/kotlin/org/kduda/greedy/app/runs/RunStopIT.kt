package org.kduda.greedy.app.runs

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.testing.containers.SparkConnectContainer
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.nio.file.Path
import kotlin.random.Random

/** Searches stopped while Spark works on them, and what is left of them. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DirtiesContext
class RunStopIT {
	@Autowired
	private lateinit var requests: RunRequests

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var progress: RunProgress

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var deletion: DatasetDeletion

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val owner by lazy { TestUsers.create(jdbc, "stopping") }

	/** This app has started what other tests left in the queue. */
	@BeforeEach
	fun waitForOthers() {
		jdbc.update("update runs set status = 'CANCELLED' where status = 'QUEUED'")
		SparkStack.eventually(WAIT_SECONDS) { progress.running().isEmpty() } shouldBe true
	}

	private fun stored(input: String): DatasetId =
		GoldenCorpus.fromSystemProperties().input(input).let { store.store(owner, "x.csv", Files.newInputStream(it)) }

	private fun search(dataset: DatasetId) = requests.submit(owner, dataset, Mode.INFORMATION_SYSTEM, Heuristic.M).id

	private fun run(id: RunId) = checkNotNull(runs.find(owner, id))

	private fun ended(id: RunId) =
		SparkStack.eventually(WAIT_SECONDS) { run(id).status !in listOf(RunStatus.QUEUED, RunStatus.RUNNING) } shouldBe true

	private fun rules(id: RunId) = SparkStack.single("select count(*) from rules where run_id = ${id.value}")

	private fun statistics(id: RunId) = runs.statistics(owner, id).sumOf { it.rules }

	@Test
	fun `a search tells how far it is, and stopped it ends soon without rules or work in Spark`() {
		val id = search(stored(LARGE))
		SparkStack.eventually(WAIT_SECONDS) { run(id).round > 0 } shouldBe true
		run(id).status shouldBe RunStatus.RUNNING

		val start = System.nanoTime()
		requests.stop(owner, id)
		ended(id)

		(System.nanoTime() - start) / NANOS shouldBeLessThan SOON
		run(id).status shouldBe RunStatus.CANCELLED
		run(id).errorCode shouldBe null
		rules(id) shouldBe 0
		SparkStack.eventually(WAIT_SECONDS) { jobs("Start") == jobs("End") } shouldBe true
	}

	@Test
	fun `stopped at any moment a search has no rules, or all of them`() {
		val dataset = stored(SMALL)
		// the first ones on a new server take several times as long
		repeat(3) { ended(search(dataset)) }
		val start = System.nanoTime()
		val whole = search(dataset)
		ended(whole)
		val duration = (System.nanoTime() - start) / MILLION
		val all = rules(whole)
		run(whole).round shouldBeGreaterThan 0

		// one moment in each tenth of the time it takes, and some after its end
		val outcomes =
			List(MOMENTS) { moment ->
				val id = search(dataset)
				Thread.sleep(((moment + Random.nextDouble()) * duration / TENTHS).toLong())
				requests.stop(owner, id)
				ended(id)
				val run = run(id)
				withClue("$run") {
					run.status shouldBeIn listOf(RunStatus.CANCELLED, RunStatus.SUCCEEDED)
					rules(id) shouldBe if (run.status == RunStatus.SUCCEEDED) all else 0
					statistics(id) shouldBe rules(id)
				}
				"${run.status} after round ${run.round}"
			}

		println("Stopping: a whole search takes $duration ms and finds $all rules; stopped: $outcomes")
	}

	@Test
	fun `a file deleted during its search is gone soon, with the search`() {
		val dataset = stored(LARGE)
		val going = search(dataset)
		SparkStack.eventually(WAIT_SECONDS) { run(going).round > 0 } shouldBe true
		val start = System.nanoTime()

		deletion.request(owner, dataset) shouldBe true

		SparkStack.eventually(WAIT_SECONDS) { store.find(owner, dataset) == null } shouldBe true
		(System.nanoTime() - start) / NANOS shouldBeLessThan SOON
		runs.find(owner, going) shouldBe null
		rules(going) shouldBe 0
	}

	private fun jobs(event: String) = SparkConnectContainer.shared.eventsWith("\"Event\":\"SparkListenerJob$event\"").size

	companion object {
		/** Going for seconds, with several rounds. */
		private const val LARGE = "fixtures/tic-tac-toe"
		private const val SMALL = "fixtures/paper-sample"
		private const val WAIT_SECONDS = 90
		private const val TENTHS = 10
		private const val MOMENTS = 13
		private const val SOON = 15L
		private const val NANOS = 1_000_000_000L
		private const val MILLION = 1_000_000L

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			SparkStack.register(registry)
			registry.add("greedy.uploads.directory") { directory }
			registry.add("greedy.searches.at-once") { "2" }
		}
	}
}
