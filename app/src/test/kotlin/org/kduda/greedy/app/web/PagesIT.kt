package org.kduda.greedy.app.web

import com.google.gson.JsonObject
import com.microsoft.playwright.Browser.NewContextOptions
import com.microsoft.playwright.Page
import com.microsoft.playwright.assertions.LocatorAssertions.IsVisibleOptions
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import com.microsoft.playwright.options.ColorScheme
import com.microsoft.playwright.options.ScreenshotAnimations
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.kduda.greedy.app.BrowserStack
import org.kduda.greedy.app.TestUser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.runs.RunRequests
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
import java.nio.file.Files
import java.nio.file.Path

/** Every page as people see it: on a phone and on a desk, light and dark, in both languages, with only a keyboard. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class PagesIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var requests: RunRequests

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val admin by lazy { TestUsers.withPassword(jdbc, "pages", Role.ADMIN) }

	/** Every page there is, by its name, with everything it can show. */
	private val pages by lazy {
		val name = "a_name_without_a_single_place_to_break_it_".repeat(4) + ".csv"
		val file = store.store(admin.id, name, "colour,size,decision\nred,1,yes\nblue,2,no\nred,2,yes\n".byteInputStream())
		val refused = store.store(admin.id, "refused.csv", "a\n1\n".byteInputStream())
		val done = requests.submit(admin.id, file, Mode.INFORMATION_SYSTEM, Heuristic.M)
		requests.submit(admin.id, file, Mode.INFORMATION_SYSTEM, Heuristic.MAX_COV)
		SparkStack.eventually(WAIT_SECONDS) {
			SparkStack.single("select count(*) from runs where dataset_id = ${file.value} and status = 'SUCCEEDED'") == 2L
		} shouldBe true
		// its file never arrives
		val arriving = store.create(admin.id, name, 1, null)
		val waiting = requests.submit(admin.id, arriving, Mode.DECISION_TABLE, Heuristic.LOG)
		mapOf(
			"upload" to "/",
			"files" to "/files",
			"file" to "/files/${key(file.value)}",
			"comparison" to "/files/${key(file.value)}/compare",
			"refused file" to "/files/${key(refused.value)}",
			"result" to "/results/${done.key}",
			"waiting result" to "/results/${waiting.key}",
			"help" to "/help",
			"users" to "/admin/users",
			"password" to "/account/password",
			"error" to "/results/none",
		)
	}

	private fun key(dataset: Long) =
		jdbc.queryForObject("select key::text from datasets where id = ?", String::class.java, dataset)

	private fun <T> open(
		width: Int,
		scheme: String,
		language: String = "en",
		user: TestUser? = admin,
		look: (Page) -> T,
	): T {
		val options =
			NewContextOptions()
				.setViewportSize(width, HEIGHT)
				.setColorScheme(ColorScheme.valueOf(scheme))
				.setLocale(language)
		return BrowserStack.page(port, user, options, expected = Regex("status of 40[04]|ERR_FAILED"), look = look)
	}

	/** A picture of the page in `app/build/pages`, for people. */
	private fun Page.keep(
		name: String,
		width: Int,
		scheme: String,
	) {
		val file = Path.of("build", "pages", "${name.replace(' ', '-')}-$width-${scheme.lowercase()}.png")
		screenshot(
			Page
				.ScreenshotOptions()
				.setPath(file)
				.setFullPage(true)
				.setAnimations(ScreenshotAnimations.DISABLED),
		)
	}

	private fun Page.wrong(): List<String> = CHECKS.flatMap { evaluate(it) as List<*> }.map { "$it" }

	@ParameterizedTest
	@CsvSource("375,LIGHT,en", "375,DARK,pl", "1280,LIGHT,pl", "1280,DARK,en")
	fun `every page fits, lines up, says what its controls are and can be read`(
		width: Int,
		scheme: String,
		language: String,
	) {
		assertSoftly {
			open(width, scheme, language, user = null) { page ->
				page.navigate("/login?failed")
				page.keep("login", width, scheme)
				withClue("login") { page.wrong() shouldBe emptyList() }
			}
			open(width, scheme, language) { page ->
				for ((name, path) in pages) {
					page.navigate(path)
					page.keep(name, width, scheme)
					page.locator("details").all().forEach { it.evaluate("details => { details.open = true; }") }
					withClue(name) { page.wrong() shouldBe emptyList() }
				}
				page.navigate("/admin/users")
				page.locator("button[command=show-modal]").first().click()
				page.keep("deleting a user", width, scheme)
				withClue("deleting a user") { page.wrong() shouldBe emptyList() }
			}
		}
	}

	@ParameterizedTest
	@CsvSource("375,LIGHT,pl", "1280,DARK,en")
	fun `the upload page lines up and can be read with a file, a problem and a pause`(
		width: Int,
		scheme: String,
		language: String,
	) {
		val good = Files.writeString(directory.resolve("states-$width.csv"), "name,decision\n${"long ".repeat(60)},yes\n")
		val bad = Files.writeString(directory.resolve("states-bad-$width.csv"), "a,b\n1,2\n3\n")
		assertSoftly {
			open(width, scheme, language) { page ->
				page.navigate("/")
				page.locator("#file").setInputFiles(bad)
				assertThat(page.locator("#problem")).isVisible()
				page.keep("upload refused", width, scheme)
				withClue("a problem") { page.wrong() shouldBe emptyList() }

				page.route("**/uploads") { it.abort() }
				page.locator("#file").setInputFiles(good)
				assertThat(page.locator("#paused")).isVisible(IsVisibleOptions().setTimeout(WAIT_SECONDS * 1_000.0))
				page.keep("upload paused", width, scheme)
				withClue("a file and a pause") { page.wrong() shouldBe emptyList() }
			}
		}
	}

	/** The faces that the letters of the page come from. */
	private fun Page.faces(): Set<String> {
		val browser = context().newCDPSession(this)
		listOf("DOM.enable", "CSS.enable").forEach(browser::send)
		val document = browser.send("DOM.getDocument").getAsJsonObject("root").get("nodeId")
		val everything =
			JsonObject().apply {
				add("nodeId", document)
				addProperty("selector", "body *")
			}
		return browser
			.send("DOM.querySelectorAll", everything)
			.getAsJsonArray("nodeIds")
			.flatMap { node ->
				browser.send("CSS.getPlatformFontsForNode", JsonObject().apply { add("nodeId", node) }).getAsJsonArray("fonts")
			}.map { it.asJsonObject.get("familyName").asString }
			.toSet()
	}

	@Test
	fun `Polish letters come from the same face as the letters around them`() {
		open(1280, "LIGHT", "pl") { page ->
			assertSoftly {
				for ((name, path) in pages) {
					page.navigate(path)
					withClue(name) { (page.faces() - FACES).shouldBeEmpty() }
				}
			}
		}
	}

	@Test
	fun `the keyboard reaches everything, and shows where it is`() {
		open(1280, "LIGHT") { page ->
			assertSoftly {
				for ((name, path) in pages) {
					page.navigate(path)
					val reached = generateSequence { page.keyboard().press("Tab").let { page.evaluate(FOCUS) as String? } }.take(MANY)
					val stops = reached.toList()
					withClue(name) {
						stops.size shouldBeGreaterThan 3
						stops.filter { it.startsWith("invisible") }.shouldBeEmpty()
						stops.size shouldBe minOf(page.evaluate(REACHABLE) as Int, MANY)
					}
				}
			}
		}
	}

	@Test
	fun `the style that was chosen holds on every page`() {
		open(1280, "LIGHT") { page ->
			page.navigate("/admin/users")
			val light = page.evaluate(BACKGROUND)
			page.getByText("Appearance").click()
			page.getByText("Dark").click()

			assertThat(page).hasURL("http://localhost:$port/admin/users")
			assertThat(page.locator("html")).hasAttribute("data-theme", "dark")
			page.navigate("/")
			(page.evaluate(BACKGROUND) == light) shouldBe false
		}
	}

	@Test
	fun `a temporary password can be copied, and a user is deleted after a question`() {
		val name = "copied-${System.nanoTime()}"
		open(1280, "LIGHT") { page ->
			page.context().grantPermissions(listOf("clipboard-read", "clipboard-write"))
			page.navigate("/admin/users")
			page.getByLabel("User name").last().fill(name)
			page.getByText("Create user").click()

			page.locator("[data-copy]").click()
			assertThat(page.locator("[data-copy]")).hasText("Copied")
			page.evaluate("navigator.clipboard.readText()") shouldBe page.locator("#made").textContent()

			val row = page.locator("tr", Page.LocatorOptions().setHasText(name))
			row.locator("button[command=show-modal]").click()
			assertThat(row.locator("dialog")).isVisible()
			row.getByText("Cancel").click()
			assertThat(row.locator("dialog")).isHidden()
			row.locator("button[command=show-modal]").click()
			row.locator("input[name=confirmation]").fill(name)
			row.getByText("Delete the user and all their data").click()
			SparkStack.eventually(WAIT_SECONDS) {
				jdbc.queryForObject("select count(*) from users where username = ?", Long::class.java, name) == 0L
			} shouldBe true
		}
	}

	companion object {
		/** What the browser's container has for text, for headings and for what is in files. */
		private val FACES = setOf("Liberation Sans", "Liberation Serif", "Liberation Mono")

		private const val HEIGHT = 800
		private const val WAIT_SECONDS = 90

		/** Enough places to stop at; the list of users is longer when other tests have made many. */
		private const val MANY = 200
		private const val BACKGROUND = "getComputedStyle(document.body).backgroundColor"
		private val CHECKS =
			listOf("/page-checks.js", "/alignment-checks.js")
				.map { checkNotNull(PagesIT::class.java.getResource(it)).readText() }

		/** What has the focus, or null once it has left the page. */
		private const val FOCUS = """() => {
			const element = document.activeElement;
			if (!element || element === document.body) return null;
			const style = getComputedStyle(element);
			const seen = style.outlineStyle !== "none" && parseFloat(style.outlineWidth) > 0;
			return (seen ? "" : "invisible: ") + element.outerHTML.slice(0, 100);
		}"""

		/** How many places the keyboard should stop at: each control, but one for each group of radio buttons. */
		private const val REACHABLE = """() => {
			const controls = [...document.querySelectorAll("a, button, summary, select, textarea, input, [tabindex='0']")]
				.filter((e) => e.checkVisibility({ visibilityProperty: true }) && !e.disabled && e.type !== "radio");
			return controls.length + document.querySelectorAll("input[type=radio]:checked").length;
		}"""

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
