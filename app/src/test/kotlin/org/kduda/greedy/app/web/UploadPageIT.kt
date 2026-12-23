package org.kduda.greedy.app.web

import com.microsoft.playwright.Page
import com.microsoft.playwright.Route
import com.microsoft.playwright.assertions.LocatorAssertions
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.BrowserStack
import org.kduda.greedy.app.TestUser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.runs.SparkStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.nio.file.Path

/** The first page as a person uses it: choose a file, look at it, find rules, whatever happens on the way. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class UploadPageIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	@TempDir
	private lateinit var files: Path

	private val user by lazy { TestUsers.withPassword(jdbc, "upload") }

	private fun file(
		name: String,
		text: String = "colour,size,decision\nred,1,yes\nblue,2,no\n",
	): Path = Files.writeString(files.resolve(name), text)

	/** Of a few chunks, each row different from the others. */
	private fun large(name: String) =
		file(name, "number,parity\n" + (1..ROWS).joinToString("") { "$it,${if (it % 2 == 0) "even" else "odd"}\n" })

	private fun <T> open(
		expected: Regex? = null,
		user: TestUser = this.user,
		look: (Page) -> T,
	): T =
		BrowserStack.page(port, user, expected = expected) { page ->
			page.navigate("/")
			look(page)
		}

	private fun Page.choose(file: Path) = locator("#file").setInputFiles(file)

	private fun Page.find() = locator("#find").click()

	private fun Page.says(
		element: String,
		text: String,
	) = assertThat(locator(element)).containsText(text, LONG_TEXT)

	/** Lets the first chunk through and holds the others until [release]. */
	private class Gate(
		private val page: Page,
	) {
		private val held = mutableListOf<Route>()
		private var chunks = 0
		private var open = false

		init {
			page.route("**/uploads/*") { route ->
				if (route.request().method() == "PATCH" && chunks++ > 0 && !open) held += route else route.resume()
			}
		}

		/** Waits until the first chunk has arrived. */
		fun reached() = apply { page.waitForCondition { held.isNotEmpty() } }

		fun release() {
			open = true
			held.forEach(Route::resume)
			held.clear()
		}
	}

	private fun uploads(name: String): List<Map<String, Any?>> =
		jdbc.queryForList("select status, size_bytes from datasets where owner_id = ? and name = ?", user.id.value, name)

	@Test
	fun `a file is looked into, sent, and searched before it has arrived`() {
		open { page ->
			val gate = Gate(page)
			page.choose(large("early.csv"))

			page.says("#preview-columns", "Columns: 2.")
			assertThat(page.locator("#preview-head")).hasText("numberparity")
			page.says("#state", "Sent: ")
			page.getByLabel("log", Page.GetByLabelOptions().setExact(true)).check()
			page.find()
			page.says("#waiting", "as soon as the file has arrived")
			assertThat(page.locator("#find")).isDisabled()
			gate.release()

			page.waitForURL("**/results/*")
			assertThat(page.locator("main")).containsText("log")
		}
	}

	@Test
	fun `names and values are text, whatever is in them`() {
		val name = "<img src=x onerror=alert(1)>.csv"
		open { page ->
			page.choose(file(name, "<script>alert(1)</script>,\"&lt;b\"\n<b>1</b>,\"\"\"><svg onload=alert(1)>\"\n"))

			assertThat(page.locator("#chosen-name")).hasText(name)
			assertThat(page.locator("#preview-head th").first()).hasText("<script>alert(1)</script>")
			assertThat(page.locator("#preview-head th").nth(1)).hasText("&lt;b")
			assertThat(page.locator("#preview-body td").nth(1)).hasText("\"><svg onload=alert(1)>")
			page.says("#state", "The file has arrived.")
		}
	}

	@Test
	fun `a file that would be refused is not sent, and another can be chosen`() {
		val sent = mutableListOf<String>()
		open { page ->
			page.onRequest { if ("/uploads" in it.url()) sent += it.url() }
			page.choose(file("ragged.csv", "a,b\n1,2\n3\n"))
			page.says("#problem", "Row 3 has 1 value, but the header has 2 columns.")
			page.choose(file("semicolons.csv", "a;b\n1;2\n"))
			page.says("#problem", "separated by “;”")
			page.choose(file("large.csv", "x".repeat(MAX_KB * 1024 + 1)))
			page.says("#problem", "The file is too large. A file may take 512.0 KB at most.")
			sent shouldHaveSize 0

			page.choose(file("good.csv"))
			page.says("#state", "The file has arrived.")
			assertThat(page.locator("#problem")).isHidden()
		}
	}

	@Test
	fun `a file that no longer fits is refused with the server's words`() {
		val full = TestUsers.withPassword(jdbc, "full")
		open(expected = Regex("status of 413"), user = full) { page ->
			repeat(FILES) {
				page.choose(file("$it.csv"))
				page.says("#state", "The file has arrived.")
				page.locator("#other").click()
			}
			page.choose(file("one too many.csv"))

			page.says("#problem", "You have $FILES files, and you cannot have more.")
		}
	}

	@Test
	fun `a file chosen again goes on where it stopped`() {
		val file = large("again.csv")
		val offsets = mutableListOf<String?>()
		open { page ->
			val gate = Gate(page)
			page.choose(file)
			gate.reached()
			page.unrouteAll()
			page.reload()
			page.onRequest { if (it.method() == "PATCH") offsets += it.headerValue("Upload-Offset") }
			page.choose(file)

			page.says("#state", "The file has arrived.")
			page.find()
			page.waitForURL("**/results/*")
		}
		offsets.first()!!.toInt() shouldBeGreaterThanOrEqual CHUNK
		uploads("again.csv") shouldHaveSize 1
	}

	@Test
	fun `a session that ends half-way pauses the file until the next login`() {
		open(expected = Regex("status of 40[13]")) { page ->
			val gate = Gate(page)
			page.choose(large("paused.csv"))
			page.says("#state", "Sent: ")
			gate.reached()
			page.context().clearCookies()
			gate.release()

			page.says("#paused-text", "You were logged out")
			page.locator("#continue").click()
			page.says("#paused-text", "You were logged out")

			val login = page.waitForPopup { page.locator("#login").click() }
			login.getByLabel("User name").fill(user.username)
			login.getByLabel("Password").fill(user.password)
			login.locator("form[action='/login'] button").click()
			login.waitForURL("**/")
			page.locator("#continue").click()

			page.says("#state", "The file has arrived.")
			page.find()
			page.waitForURL("**/results/*")
		}
		uploads("paused.csv") shouldHaveSize 1
	}

	@Test
	fun `a lost connection pauses the file, which then goes on`() {
		open(expected = Regex("ERR_INTERNET_DISCONNECTED|ERR_FAILED")) { page ->
			val gate = Gate(page)
			page.choose(large("offline.csv"))
			gate.reached()
			page.context().setOffline(true)
			gate.release()
			page.says("#paused-text", "The connection was lost.")

			page.context().setOffline(false)
			page.locator("#continue").click()
			page.says("#state", "The file has arrived.")
		}
		uploads("offline.csv") shouldHaveSize 1
	}

	@Test
	fun `another file takes the place of one that is on its way`() {
		open { page ->
			val gate = Gate(page)
			page.choose(large("dropped.csv"))
			page.says("#state", "Sent: ")
			gate.reached()
			page.locator("#other").click()
			gate.release()
			page.choose(file("kept.csv"))

			page.says("#state", "The file has arrived.")
			page.waitForCondition { uploads("dropped.csv").isEmpty() }
		}
	}

	companion object {
		private const val CHUNK = 64 * 1024
		private const val ROWS = 20_000
		private const val MAX_KB = 512
		private const val FILES = 3
		private val LONG_TEXT = LocatorAssertions.ContainsTextOptions().setTimeout(20_000.0)

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			SparkStack.register(registry)
			registry.add("greedy.uploads.directory") { directory }
			registry.add("greedy.uploads.chunk-size") { "${CHUNK}B" }
			registry.add("greedy.uploads.max-size") { "${MAX_KB}KB" }
			registry.add("greedy.limits.files-per-user") { "$FILES" }
		}
	}
}
