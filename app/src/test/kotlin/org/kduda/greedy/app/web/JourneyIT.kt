package org.kduda.greedy.app.web

import com.microsoft.playwright.Browser.NewContextOptions
import com.microsoft.playwright.FileChooser
import com.microsoft.playwright.Page
import com.microsoft.playwright.Route
import com.microsoft.playwright.assertions.LocatorAssertions.ContainsTextOptions
import com.microsoft.playwright.assertions.LocatorAssertions.HasCountOptions
import com.microsoft.playwright.assertions.LocatorAssertions.IsVisibleOptions
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import com.microsoft.playwright.options.ColorScheme
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.kduda.greedy.app.BrowserStack
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Path

/**
 * The whole way through the app, from the account to the rules and to the deleted file, with nothing but the keyboard.
 * Whatever a page reports to the console fails the test, so also everything that the security policy blocks.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class JourneyIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val admin by lazy { TestUsers.withPassword(jdbc, "journey-admin", Role.ADMIN) }

	/** Presses Tab until [selector] has the focus, as a person does who has no mouse. */
	private fun Page.reach(selector: String) {
		repeat(MANY_TABS) {
			if (evaluate("selector => document.activeElement.matches(selector)", selector) == true) return
			keyboard().press("Tab")
		}
		error("the keyboard does not reach $selector on ${url()}")
	}

	/** Follows the link or sends the form of [selector], which leads to [url]. */
	private fun Page.follow(
		selector: String,
		url: String,
	) {
		reach(selector)
		keyboard().press("Enter")
		waitForURL(url)
	}

	private fun Page.enter(
		selector: String,
		text: String,
	) {
		reach(selector)
		keyboard().insertText(text)
	}

	/** Chooses the option [selector] in a group that Tab enters at the chosen one. */
	private fun Page.pick(
		group: String,
		selector: String,
	) {
		reach("input[name=$group]")
		repeat(MANY_TABS) {
			if (locator(selector).isChecked) return
			keyboard().press("ArrowDown")
		}
		error("the arrows do not reach $selector")
	}

	/** An account that the admin makes for [name]: its temporary password. */
	private fun invited(
		name: String,
		options: () -> NewContextOptions,
	): String =
		BrowserStack.page(port, admin, options()) { page ->
			page.navigate("/admin/users")
			page.enter("#username", name)
			page.follow("form[action='/admin/users'] button[type=submit]", "**/admin/users")
			checkNotNull(page.locator("#made").textContent())
		}

	@ParameterizedTest
	@CsvSource("en, LIGHT", "pl, DARK")
	fun `a new user gets from the first login to rules, with the keyboard only`(
		language: String,
		scheme: ColorScheme,
	) {
		val options = { NewContextOptions().setLocale(language).setColorScheme(scheme).setAcceptDownloads(true) }
		val name = "journey-$language-${System.nanoTime()}"
		val temporary = invited(name, options)
		BrowserStack.page(port, options = options()) { page ->
			// from the start: Playwright does not wait until the browser hands it the choice of files
			val choosers = mutableListOf<FileChooser>()
			page.onFileChooser(choosers::add)
			page.navigate("/")
			page.enter("#username", name)
			page.enter("#password", temporary)
			page.follow("main button[type=submit]", "**/account/password")

			page.enter("#current", temporary)
			page.enter("#new", PASSWORD)
			page.enter("#repeated", PASSWORD)
			page.follow("main button[type=submit]", "**/")

			page.reach("#file")
			page.keyboard().press("Enter")
			page.waitForCondition { choosers.isNotEmpty() }
			choosers.single().setFiles(golden.input("public/lenses"))
			assertThat(page.locator("#preview")).isVisible()
			page.follow("#find", "**/results/*")

			assertThat(page.locator("#rules tbody tr")).hasCount(LENSES_RULES, SLOWLY)
			page.reach("#formats a")
			val saved = page.waitForDownload { page.keyboard().press("Enter") }
			val copy = directory.resolve("$name.csv").also(saved::saveAs)
			copy.toFile().readText() shouldBe
				checkNotNull(golden.output(golden.cases().single { it.id == "public/lenses dt m" }, "csv")).toFile().readText()

			// once more, in another way
			page.follow("main a[href^='/files/']", "**/files/*")
			page.pick("heuristic", "#heuristic-log")
			page.follow("main > form button[type=submit]", "**/results/*")
			assertThat(page.locator("#rules")).isVisible(IsVisibleOptions().setTimeout(A_SEARCH))
			page.follow("main a[href^='/files/']", "**/files/*")
			page.follow("#compare", "**/compare")
			assertThat(page.locator("tbody tr")).hasCount(2)

			page.follow("main a[href^='/files/']", "**/files/*")
			page.reach("button[command=show-modal]")
			page.keyboard().press("Enter")
			page.follow("dialog button.btn-error", "**/files")
			assertThat(page.locator("main")).not().containsText("lenses.csv", ContainsTextOptions().setTimeout(A_SEARCH))
		}
	}

	/** The server refuses a part without reading all of it, and may hang up; the browser has to see the refusal still. */
	@Test
	fun `a login that ends while a large part of a file is sent is noticed`() {
		val file = directory.resolve("large.csv")
		file.toFile().bufferedWriter().use { csv -> repeat(LARGE_ROWS) { csv.write(if (it == 0) "a,b\n" else "1,2\n") } }
		BrowserStack.page(port, admin, expected = Regex("status of 401|ERR_CONNECTION")) { page ->
			page.navigate("/")
			val held = mutableListOf<Route>()
			page.route("**/uploads/*") { if (it.request().method() == "PATCH") held += it else it.resume() }
			page.locator("#file").setInputFiles(file)
			page.waitForCondition { held.isNotEmpty() }
			page.context().clearCookies()
			held.forEach(Route::resume)

			assertThat(page.locator("#paused-text")).containsText("You were logged out")
		}
	}

	companion object {
		/** More than a part of 32 MB. */
		private const val LARGE_ROWS = 10_000_000
		private const val PASSWORD = "a long way to go"

		/** The list of users, with its buttons, is long when other tests have made many. */
		private const val MANY_TABS = 1_000
		private const val LENSES_RULES = 10
		private const val A_SEARCH = 60_000.0
		private val SLOWLY = HasCountOptions().setTimeout(A_SEARCH)
		private val golden = GoldenCorpus.fromSystemProperties()

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			SparkStack.register(registry)
			registry.add("greedy.uploads.directory") { directory }
			registry.add("greedy.searches.at-once") { "1" }
		}
	}
}
