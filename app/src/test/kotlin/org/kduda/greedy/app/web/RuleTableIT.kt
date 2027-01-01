package org.kduda.greedy.app.web

import com.microsoft.playwright.Browser.NewContextOptions
import com.microsoft.playwright.Locator.ClickOptions
import com.microsoft.playwright.Page
import com.microsoft.playwright.Route
import com.microsoft.playwright.Route.FulfillOptions
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import com.microsoft.playwright.options.AriaRole
import com.microsoft.playwright.options.KeyboardModifier
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.BrowserStack
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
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
import java.net.URI
import java.nio.file.Path
import java.util.regex.Pattern

/** The rules of a result, read in a browser. The rules are made up; no search has found them. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class RuleTableIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val user by lazy { TestUsers.withPassword(jdbc, "table") }

	/** The address of a result whose rules are the rows of [select]: column, conditions, decision, coverage, length. */
	private fun result(select: String): String {
		val file = store.store(user.id, "x.csv", "colour,size,d\nred,1,yes\nblue,2,no\n".byteInputStream())
		SparkStack.eventually(WAIT_SECONDS) { store.find(user.id, file)?.status == DatasetStatus.READY } shouldBe true
		val run = checkNotNull(runs.create(user.id, file, Mode.INFORMATION_SYSTEM, Heuristic.M))
		SparkStack.execute(
			"insert into rules (run_id, owner_id, decision_attr, condition_attrs, condition_values, decision, " +
				"support, length) " +
				"select ${run.id.value}, ${user.id.value}, r.* from ($select) r",
		)
		jdbc.update(
			"insert into run_statistics select run_id, owner_id, decision_attr, count(*), min(support), max(support), " +
				"sum(support), min(length), max(length), sum(length) from rules where run_id = ? group by 1, 2, 3",
			run.id.value,
		)
		jdbc.update("update runs set status = 'SUCCEEDED' where id = ?", run.id.value)
		return "/results/${run.key}"
	}

	private fun <T> open(
		path: String,
		expected: Regex? = null,
		look: (Page) -> T,
	): T =
		BrowserStack.page(port, user, expected = expected) { page ->
			page.navigate(path)
			look(page)
		}

	private fun Page.rows() = locator("#rules tbody tr")

	@Test
	fun `rules are read, sorted, searched and paged without leaving the page`() {
		open(result(MANY)) { page ->
			assertThat(page.rows()).hasCount(PAGE)
			assertThat(page.rows().first()).containsText(A_RULE)
			page.evaluate("window.first = true")

			page.getByText("More rules").click()
			assertThat(page.rows().first()).containsText("d51")
			page.getByText("More rules").click()
			assertThat(page.rows()).hasCount(20)
			assertThat(page.getByText("More rules")).hasCount(0)
			page.getByText("Back to the first rules").click()
			assertThat(page.rows().first()).containsText("999")

			page.locator("#rules th a").click()
			assertThat(page.locator("#rules th[aria-sort=ascending]")).hasText("Length")
			assertThat(page.rows().first()).containsText("d3")

			page.getByLabel("Text in a value").fill("V12")
			page.getByLabel("Text in a value").press("Enter")
			// v12 and v120
			assertThat(page.rows()).hasCount(2)
			page.getByLabel("Rules for").selectOption("2")
			page.locator("#rules button[type=submit]").click()
			assertThat(page.rows()).hasCount(0)
			assertThat(page.locator("#rules")).containsText("No rule matches.")

			URI(page.url()).query shouldBe "sort=length&column=2&text=V12"
			page.evaluate("window.first") shouldBe true
			page.goBack()
			assertThat(page.rows()).hasCount(2)
			page.reload()
			assertThat(page.rows()).hasCount(2)
			page.getByText("Show all rules").click()
			assertThat(page.rows()).hasCount(PAGE)
		}
	}

	@Test
	fun `a page of rules can be opened in a new tab`() {
		open(result(MANY)) { page ->
			val tab =
				page.context().waitForPage {
					page.getByText("More rules").click(ClickOptions().setModifiers(listOf(KeyboardModifier.CONTROL)))
				}

			assertThat(tab.rows().first()).containsText("d51")
			assertThat(page.rows().first()).containsText(A_RULE)
		}
	}

	@Test
	fun `new rules are announced, and the keyboard goes on from them`() {
		open(result(MANY)) { page ->
			page.evaluate(
				"""window.heard = []; new MutationObserver(() => heard.push(document.getElementById("rules-shown").textContent))
					.observe(document.getElementById("rules-shown"), { childList: true })""",
			)
			assertThat(page.locator("#rules-shown")).hasRole(AriaRole.STATUS)
			assertThat(page.locator("#rules-shown")).isEmpty()

			page.getByText("More rules").press("Enter")
			assertThat(page.locator("#rules-shown")).hasText("Rules shown: 50.")
			assertThat(page.locator("#rules h2")).isFocused()
			page.getByText("More rules").press("Enter")
			assertThat(page.locator("#rules-shown")).hasText("Rules shown: 20.")
			page.getByText("Back to the first rules").press("Enter")
			assertThat(page.locator("#rules-shown")).hasText("Rules shown: 50.")

			page.getByLabel("Text in a value").fill("v12")
			page.getByLabel("Text in a value").press("Enter")
			assertThat(page.locator("#rules-shown")).hasText("Rules shown: 2.")
			assertThat(page.getByLabel("Text in a value")).isFocused()
			page.getByLabel("Text in a value").fill("none")
			page.getByLabel("Text in a value").press("Enter")
			assertThat(page.locator("#rules-shown")).hasText("No rule matches. Change the text or the column.")
		}
	}

	@Test
	fun `the same sentence is announced again for other rules`() {
		open(result(MANY.replace("120", "160"))) { page ->
			page.getByText("More rules").click()
			assertThat(page.locator("#rules-shown")).hasText("Rules shown: 50.")
			page.evaluate(
				"""window.heard = []; new MutationObserver(() => heard.push(document.getElementById("rules-shown").textContent))
					.observe(document.getElementById("rules-shown"), { childList: true })""",
			)
			page.getByText("More rules").click()
			assertThat(page.rows().first()).containsText("d101")
			page.waitForCondition { page.evaluate("heard.length") == 2 }

			page.evaluate("heard") shouldBe listOf("", "Rules shown: 50.")
		}
	}

	@Test
	fun `rules that do not arrive are not passed over in silence`() {
		open(
			result(MANY),
			expected = Regex("Failed to load resource|Status Error Code 500|htmx:"),
		) { page ->
			for (failure in listOf<(Route) -> Unit>({ it.abort() }, { it.fulfill(FulfillOptions().setStatus(500)) })) {
				val address = page.url()
				page.route("**/results/*after=*", failure)
				page.getByText("More rules").click()

				assertThat(page.locator("#rules-trouble")).hasText("The rules did not arrive. Check your connection and try again.")
				// the link is at the end of a long table
				assertThat(page.locator("#rules-trouble")).isInViewport()
				assertThat(page.rows()).hasCount(PAGE)
				assertThat(page.rows().first()).containsText("d1")
				page.url() shouldBe address

				page.unrouteAll()
				page.getByText("More rules").click()
				assertThat(page.rows().first()).containsText("d51")
				assertThat(page.locator("#rules-trouble")).isHidden()
				page.getByText("Back to the first rules").click()
				assertThat(page.rows().first()).containsText("d1")
			}
		}
	}

	@Test
	fun `a result that is gone meanwhile says so`() {
		val path = result(MANY)
		open(path, expected = Regex("status of 404|Status Error Code 404")) { page ->
			jdbc.update("update runs set key = gen_random_uuid() where key = ?::uuid", path.substringAfterLast('/'))
			page.getByText("More rules").click()

			assertThat(page.locator("h1")).not().containsText("x.csv")
		}
	}

	@Test
	fun `rules are sorted on a phone too`() {
		val path = result("select 2, '{0,1}'::int[], array['red', '1'], 'd' || i, i, 3 - i from generate_series(1, 2) i")
		BrowserStack.page(port, user, NewContextOptions().setViewportSize(PHONE, PHONE)) { page ->
			page.navigate(path)
			assertThat(page.rows().first()).containsText("d2")
			page.locator("#by-length").click()
			assertThat(page.rows().first()).containsText("d2")
			page.locator("#by-coverage").click()
			assertThat(page.locator("#rules th[aria-sort=descending]")).hasText("Coverage")
			assertThat(page.locator("#by-length")).isVisible()
		}
	}

	@Test
	fun `values are text, and an empty one says so`() {
		val path =
			result("select 2, '{0,1}'::int[], array['<script>alert(1)</script>', ''], '<b>\u202Eyes</b>', 1, 2")
		open(path) { page ->
			assertThat(page.rows().first()).containsText("<script>alert(1)</script>")
			assertThat(page.rows().first()).containsText("(missing)")
			assertThat(page.rows().first()).containsText("<b>\u202Eyes</b>")
		}
	}

	@Test
	fun `long values stay out of the way, and the page opens at once`() {
		val path =
			result(
				"select 2, '{0,1}'::int[], array[repeat('long ', 2000), repeat('x', 10000)], 'd' || i, 1, 2 " +
					"from generate_series(1, 1000) i",
			)
		open(path) { page ->
			assertThat(page.rows()).hasCount(PAGE)
			// by the page's own clock, which starts when it is asked for: the browser itself takes seconds to start
			(page.evaluate("Math.round(performance.now())") as Int) shouldBeLessThan 5_000
			(page.evaluate("document.documentElement.scrollWidth <= innerWidth")) shouldBe true
			val value =
				page
					.rows()
					.first()
					.locator("details")
					.last()
			assertThat(value.locator("summary")).hasText("x".repeat(CUT) + "…")
			value.locator("summary").click()
			assertThat(value).containsText("x".repeat(10_000))
		}
	}

	companion object {
		private const val WAIT_SECONDS = 30

		/** 120 rules: every third of length 1, the coverage falling from 999. */
		private const val MANY =
			"select case when i % 2 = 0 then 0 else 2 end, case when i % 3 = 0 then '{1}'::int[] else '{0,1}' end, " +
				"case when i % 3 = 0 then array['v' || i] else array['red', 'v' || i] end, 'd' || i, 1000 - i, " +
				"case when i % 3 = 0 then 1 else 2 end from generate_series(1, 120) i"
		private val A_RULE =
			Pattern.compile("""If\s*colour\s*=\s*red\s*and\s*size\s*=\s*v1\s*then\s*d\s*=\s*d1""")
		private const val PAGE = 50
		private const val CUT = 200
		private const val PHONE = 375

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
