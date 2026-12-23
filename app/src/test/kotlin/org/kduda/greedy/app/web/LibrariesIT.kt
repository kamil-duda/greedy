package org.kduda.greedy.app.web

import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.BrowserStack
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Path
import java.util.regex.Pattern

/** What the pages load, in a real browser and under the app's security policy. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(Libraries::class)
@DirtiesContext
class LibrariesIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val user by lazy { TestUsers.withPassword(jdbc, "libraries") }

	@Test
	fun `the libraries work under the security policy, and code in the page itself does not run`() {
		BrowserStack.page(port, user, expected = CODE_IN_THE_PAGE) { page ->
			page.navigate("/libraries")

			assertThat(page.locator("#polled")).hasText(MORE_THAN_ONCE)
			assertThat(page.locator("#uploaded")).hasText("done")
			page.click("#handler")
			assertThat(page.locator("#inline")).hasText("untouched")
		}
	}

	@Test
	fun `a page leads to the login once the session has ended`() {
		BrowserStack.page(port, user, expected = Regex("401")) { page ->
			page.navigate("/")
			page.context().clearCookies()

			page.evaluate("htmx.ajax('GET', '/account/password', { swap: 'none' }).catch(() => {})")

			page.waitForURL("**/login")
		}
	}

	@Test
	fun `styles and scripts have their content in the address and stay with the browser`() {
		val browser = Browser(port)
		val page = browser.get("/login").body
		val addresses = ADDRESS.findAll(page).map { it.groupValues[1] }.toList()

		addresses shouldHaveSize 3
		for (address in addresses) {
			HASH.containsMatchIn(address) shouldBe true
			val file = browser.get(address)
			file.status shouldBe 200
			file.header("Cache-Control") shouldBe "max-age=31536000"
			file.header("Set-Cookie") shouldBe null
		}
	}

	companion object {
		private val CODE_IN_THE_PAGE = Regex("Content Security Policy.*'script-src|Executing inline (script|event handler)")
		private val MORE_THAN_ONCE = Pattern.compile("[2-9]|\\d{2,}")
		private val ADDRESS = Regex("""(?:href|src)="(/assets/[^"]+)"""")
		private val HASH = Regex("-[0-9a-f]{32}\\.(css|js)$")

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
