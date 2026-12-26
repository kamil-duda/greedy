package org.kduda.greedy.app.web

import com.microsoft.playwright.Browser.NewContextOptions
import com.microsoft.playwright.Page
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.BrowserStack
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.export.RuleFormat
import org.kduda.greedy.app.runs.NewRun
import org.kduda.greedy.app.runs.RunRequests
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Path

/** What the help page says about its example is what the app finds in the example. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class HelpIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var requests: RunRequests

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val user by lazy { TestUsers.withPassword(jdbc, "help") }

	private fun Page.texts(selector: String): List<String> =
		locator(selector).allTextContents().map { it.replace(Regex("\\s+"), " ").trim() }

	@ParameterizedTest
	@EnumSource
	fun `the example gives what the page says`(language: Language) {
		val browser = Browser(port).signIn(user)
		val (example, name) =
			BrowserStack.page(port, user, NewContextOptions().setLocale(language.code)) { page ->
				page.navigate("/help")
				listOf("href", "download").map { checkNotNull(page.locator("#example").getAttribute(it)) }
			}
		example shouldStartWith "/assets/example-${language.code}"
		val file = store.store(user.id, name, browser.get(example).body.byteInputStream())
		val runs: Map<Heuristic, NewRun> =
			Heuristic.entries.associateWith { requests.submit(user.id, file, Mode.DECISION_TABLE, it) }
		val every = requests.submit(user.id, file, Mode.INFORMATION_SYSTEM, Heuristic.M)
		SparkStack.eventually(WAIT_SECONDS) {
			SparkStack.single("select count(*) from runs where dataset_id = ${file.value} and status = 'SUCCEEDED'") ==
				Heuristic.entries.size + 1L
		} shouldBe true

		BrowserStack.page(port, user, NewContextOptions().setLocale(language.code)) { page ->
			page.navigate("/help")
			val said = Heuristic.entries.associateWith { page.texts("#method-${it.code()} .rule") }
			val numbers = page.locator("#methods tbody tr").allInnerTexts().map { it.split(Regex("\\s+")) }
			val oneOfAll = page.texts("#goal .rule").single()
			val built = page.texts("#rule .rule").last()
			val files = RuleFormat.entries.associateWith { page.locator("#format-${it.code} pre").textContent() }

			for ((heuristic, run) in runs) {
				withClue(heuristic) {
					page.navigate("/results/${run.key}")
					page.texts("#rules .rule") shouldContainExactlyInAnyOrder said.getValue(heuristic)
				}
			}
			page.navigate("/results/${every.key}")
			page.texts("#rules .rule") shouldContain oneOfAll
			page.navigate("/results/${runs.getValue(Heuristic.M).key}")
			page.texts("#rules .rule") shouldContain built

			page.navigate(
				"/files/${jdbc.queryForObject("select key from datasets where id = ?", Any::class.java, file.value)}/compare",
			)
			// the way, and how many rules, how long and how broad they are
			page
				.locator("tbody")
				.first()
				.locator("tr")
				.allInnerTexts()
				.map { it.split(Regex("\\s+")) } shouldBe numbers

			for ((format, text) in files) {
				withClue(format) {
					browser.get("/results/${runs.getValue(Heuristic.M).key}/download?format=${format.code}").body shouldBe text
				}
			}
		}
	}

	@ParameterizedTest
	@EnumSource
	fun `the contents lead to every section, by keyboard too`(language: Language) =
		BrowserStack.page(port, user, NewContextOptions().setLocale(language.code)) { page ->
			page.navigate("/files")
			page.locator("header a[href='/help']").click()
			page.waitForURL("**/help")
			for (link in page.locator("#contents a").all()) {
				link.focus()
				page.keyboard().press("Enter")
				val section = link.getAttribute("href")
				page.waitForURL("**$section")
				assertThat(page.locator("$section h2")).isInViewport()
			}
		}

	companion object {
		private const val WAIT_SECONDS = 90

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			SparkStack.register(registry)
			registry.add("greedy.uploads.directory") { directory }
			registry.add("greedy.searches.at-once") { "2" }
			// five ways to choose conditions, and once for every column
			registry.add("greedy.limits.waiting-searches-per-user") { "6" }
		}
	}
}
