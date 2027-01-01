package org.kduda.greedy.app.web

import com.microsoft.playwright.Page
import com.microsoft.playwright.Route
import com.microsoft.playwright.Route.FulfillOptions
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.BrowserStack
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.app.runs.NewRun
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger

/** Pages that show what is going on: they follow it by themselves, and rest once it is over. Nothing searches here. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ChangingPagesIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val user by lazy { TestUsers.withPassword(jdbc, "changing") }

	private fun file(
		name: String,
		text: String = "colour,size,d\nred,1,yes\nblue,2,no\n",
	): DatasetId {
		val id = store.store(user.id, name, text.byteInputStream())
		SparkStack.eventually(WAIT_SECONDS) { store.find(user.id, id)?.status == DatasetStatus.READY } shouldBe true
		return id
	}

	private fun page(file: DatasetId) = "/files/${store.find(user.id, file)!!.key}"

	private fun search(file: DatasetId): NewRun =
		checkNotNull(runs.create(user.id, file, Mode.DECISION_TABLE, Heuristic.M))

	private fun becomes(
		run: RunId,
		status: String,
		round: Int = 0,
	) = jdbc.update("update runs set status = ?, progress = ? where id = ?", status, round, run.value)

	private fun <T> open(
		path: String,
		look: (Page) -> T,
	): T =
		BrowserStack.page(port, user) { page ->
			page.navigate(path)
			// a page that was loaded again has forgotten this
			page.evaluate("window.first = true")
			look(page).also { page.evaluate("window.first") shouldBe true }
		}

	/** Nothing more is asked for. */
	private fun Page.rests() {
		val asked = mutableListOf<String>()
		onRequest { asked += it.url() }
		waitForTimeout(TWO_TURNS)
		asked.shouldBeEmpty()
	}

	@Test
	fun `the page of a file follows its search and leaves the form alone`() {
		val file = file("followed.csv")
		val run = search(file).id
		open(page(file)) { page ->
			assertThat(page.locator("#results")).containsText("Waiting for its turn")
			page.getByLabel("poly").check()
			page.getByLabel("poly").focus()

			becomes(run, "RUNNING", round = 2)
			assertThat(page.locator("#results")).containsText("Finding rules")
			becomes(run, "CANCELLED")
			assertThat(page.locator("#results")).containsText("Stopped")

			assertThat(page.getByLabel("poly")).isChecked()
			assertThat(page.getByLabel("poly")).isFocused()
			page.rests()
		}
	}

	@Test
	fun `a question that is open stays open`() {
		val file = file("asked.csv")
		val run = search(file).id
		open(page(file)) { page ->
			page.getByText("Delete this file").first().click()
			assertThat(page.locator("dialog")).isVisible()

			becomes(run, "CANCELLED")
			assertThat(page.locator("#results")).containsText("Stopped")
			assertThat(page.locator("dialog")).isVisible()
			page.getByText("Cancel").click()
			assertThat(page.locator("dialog")).isHidden()
		}
	}

	@Test
	fun `the list of files follows them too`() {
		val run = search(file("listed.csv")).id
		open("/files") { page ->
			assertThat(page.locator("#live")).containsText("Waiting for its turn")
			becomes(run, "FAILED").also { jdbc.update("update runs set error_code = 'interrupted' where id = ?", run.value) }
			assertThat(page.locator("#live")).containsText("The search was cut short on our side.")
		}
	}

	@Test
	fun `results are compared as soon as there are two`() {
		val file = file("compared.csv")
		val found = search(file)
		val other = checkNotNull(runs.create(user.id, file, Mode.DECISION_TABLE, Heuristic.LOG))

		fun finish(
			run: NewRun,
			length: Int,
		) {
			jdbc.update(
				"insert into run_statistics values (?, ?, 2, 2, 1, 3, 4, 1, ?, ?)",
				run.id.value,
				user.id.value,
				length,
				length + 1,
			)
			becomes(run.id, "SUCCEEDED")
		}
		finish(found, 2)
		BrowserStack.page(port, user) { page ->
			page.navigate(page(file))
			assertThat(page.locator("#compare")).hasCount(0)
			finish(other, 5)
			page.locator("#compare").click()

			assertThat(page.locator("tbody tr").first()).containsText("1.5")
			assertThat(page.locator("tbody tr").last()).containsText("3.0")
			assertThat(page.locator("tbody tr").last().locator("progress")).hasCount(2)
			page.locator("#open-${other.key}").click()
			page.waitForURL("**/results/${other.key}")
		}
	}

	@Test
	fun `thousands of columns do not flood the page`() {
		val names = (1..COLUMNS).joinToString(",") { "column$it" }
		val file = file("wide.csv", "$names\n${(1..COLUMNS).joinToString(",")}\n")
		open(page(file)) { page ->
			assertThat(page.locator("#live")).containsText("Rows: 1, columns: 5,000.")
			assertThat(page.locator("#columns li")).hasCount(SHOWN)
		}
		BrowserStack.page(port, user) { page ->
			page.navigate(page(file))
			page.getByText("Show all columns").click()
			assertThat(page.locator("#columns li")).hasCount(COLUMNS)
		}
	}

	@Test
	fun `a result shows how far the search is, until it is over`() {
		val run = search(file("steps.csv"))
		open("/results/${run.key}") { page ->
			val current = page.locator("[aria-current=step]")
			assertThat(current).hasText("Waiting for its turn")
			becomes(run.id, "RUNNING")
			assertThat(current).hasText("Reading your data")
			becomes(run.id, "RUNNING", round = 3)
			assertThat(current).hasText("Finding rules")
			assertThat(page.locator("#live")).containsText("Conditions in a rule so far: 3")

			becomes(run.id, "SUCCEEDED")
			assertThat(page.locator("#state")).containsText("Done: no rules found.")
			assertThat(page.locator("#stop")).hasCount(0)
			page.rests()
		}
	}

	@Test
	fun `a page that gets no answer stays as it is and asks again`() {
		val run = search(file("away.csv"))
		BrowserStack.page(port, user, expected = Regex("Failed to load resource|Status Error Code 500|htmx:")) { page ->
			page.navigate("/results/${run.key}")
			for (failure in listOf<(Route) -> Unit>({ it.abort() }, { it.fulfill(FulfillOptions().setStatus(500)) })) {
				val asked = AtomicInteger()
				page.route("**/results/**") { failure(it).also { asked.incrementAndGet() } }
				page.waitForCondition { asked.get() >= 2 }
				assertThat(page.locator("[aria-current=step]")).hasText("Waiting for its turn")
				page.unrouteAll()
			}

			becomes(run.id, "CANCELLED")
			assertThat(page.locator("#state")).hasText("Stopped")
		}
	}

	@Test
	fun `a search is stopped on its page`() {
		val waiting = search(file("waiting.csv"))
		BrowserStack.page(port, user) { page ->
			page.navigate("/results/${waiting.key}")
			page.locator("#stop").click()
			assertThat(page.locator("#state")).hasText("Stopped")
		}

		val going = search(file("going.csv"))
		becomes(going.id, "RUNNING", round = 1)
		BrowserStack.page(port, user) { page ->
			page.navigate("/results/${going.key}")
			page.locator("#stop").click()
			assertThat(page.locator("#live")).containsText("It stops within a few seconds.")
			assertThat(page.locator("#stop")).hasCount(0)
			// still so when the page has asked again
			page.waitForResponse("**/results/**") {}
			assertThat(page.locator("#live")).containsText("It stops within a few seconds.")

			becomes(going.id, "CANCELLED")
			assertThat(page.locator("#state")).hasText("Stopped")
			assertThat(page.locator("#live")).not().containsText("It stops within a few seconds.")
		}
	}

	companion object {
		private const val WAIT_SECONDS = 30
		private const val TWO_TURNS = 4500.0
		private const val COLUMNS = 5_000
		private const val SHOWN = 20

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
