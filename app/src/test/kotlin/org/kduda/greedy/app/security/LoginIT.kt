package org.kduda.greedy.app.security

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.web.Failing
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.Socket
import java.net.http.HttpResponse.BodyHandlers

/** Signing in and out over HTTP, with accounts in PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(Failing::class)
class LoginIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val browser by lazy { Browser(port) }

	@Test
	fun `a user signs in with a new session, lands on the page asked for, and signs out`() {
		val ewa = TestUsers.withPassword(jdbc, "login")
		browser.get("/account/password").location shouldBe "/login"
		browser.get("/login").status shouldBe 200
		val before = browser.session

		browser.post("/login", "username" to ewa.username.uppercase(), "password" to ewa.password).location shouldBe
			"/account/password?continue"

		val session = browser.session!!
		session shouldNotBe before
		browser.get("/no-such-page").status shouldBe 404

		browser.post("/logout").location shouldBe "/login"
		statusWith(session) shouldBe 302
	}

	@Test
	fun `whoever opens the help without a login gets there after it`() {
		val ewa = TestUsers.withPassword(jdbc, "help")
		browser.get("/help").location shouldBe "/login"
		browser.get("/login")

		browser.post("/login", "username" to ewa.username, "password" to ewa.password).location shouldBe "/help?continue"
	}

	@Test
	fun `what a browser asks for by itself does not replace the page asked for`() {
		val ewa = TestUsers.withPassword(jdbc, "icon")
		browser.get("/account/password").location shouldBe "/login"
		browser.get("/login")
		for (path in listOf("/favicon.ico", "/apple-touch-icon.png", "/.well-known/change-password")) browser.get(path)

		browser.post("/login", "username" to ewa.username, "password" to ewa.password).location shouldBe
			"/account/password?continue"
	}

	@Test
	fun `a login page that was open for too long says so instead of losing the login`() {
		val ewa = TestUsers.withPassword(jdbc, "late")
		browser.get("/login")
		browser.forgetSession()

		browser.post("/login", "username" to ewa.username, "password" to ewa.password).location shouldBe "/login?expired"

		browser.get("/login?expired").body shouldContain "This page was open for too long"
		browser.post("/login", "username" to ewa.username, "password" to ewa.password).location shouldBe "/"
	}

	@Test
	fun `the session's cookie is out of reach of scripts and other sites`() {
		val cookie = browser.get("/login").header("Set-Cookie")!!

		cookie shouldContain "HttpOnly"
		cookie shouldContain "SameSite=Lax"
		browser.get("/login").body shouldNotContain "jsessionid"
	}

	@Test
	fun `every refusal looks the same`() {
		val ewa = TestUsers.withPassword(jdbc, "refused")
		val disabled = TestUsers.withPassword(jdbc, "disabled")
		jdbc.update("update users set disabled = true where id = ?", disabled.id.value)
		val long = "ż".repeat(100)

		val refusals =
			listOf(
				browser.signIn(ewa.username, "wrong"),
				browser.signIn("nobody-at-all", "wrong"),
				browser.signIn("not a name\u0000", "wrong"),
				browser.signIn("", ""),
				browser.signIn(disabled.username, disabled.password),
				browser.signIn(ewa.username, long),
			)

		refusals.map { it.status to it.location }.toSet() shouldBe setOf(302 to "/login?failed")
		browser.get("/login?failed").body shouldContain "Wrong user name or password."
	}

	@Test
	fun `after five wrong passwords the right one is refused, until the lock ends`() {
		val ewa = TestUsers.withPassword(jdbc, "guessed")

		repeat(5) { browser.signIn(ewa.username, "wrong").location shouldBe "/login?failed" }
		browser.signIn(ewa.username, ewa.password).location shouldBe "/login?failed"

		jdbc.update("update users set locked_until = now() where id = ?", ewa.id.value)
		browser.signIn(ewa.username, ewa.password).location shouldBe "/"
	}

	@Test
	fun `an error page shows nothing of what went wrong inside`() {
		val ewa = TestUsers.withPassword(jdbc, "errors")
		browser.signIn(ewa)

		val pages =
			mapOf(
				"/no-such-page" to (404 to "There is nothing at this address"),
				"/failing/not-found" to (404 to "There is nothing at this address"),
				"/failing/not-ready" to (409 to "This is not possible now"),
				"/failing/no-statistics" to (409 to "There are no rules, so there are no statistics to save"),
				"/failing/busy" to (503 to "Only a few files can be saved at the same time"),
				"/failing/x?number=y" to (400 to "This address is not complete or not right"),
				"/failing/badly" to (500 to "Something went wrong on our side"),
				"/error" to (999 to "Something went wrong"),
			)
		for ((path, expected) in pages) {
			val page = browser.get(path)
			withClue(path) {
				page.status shouldBe (expected.first.takeIf { it < 600 } ?: 500)
				page.body shouldContain expected.second
				for (inside in INSIDES) page.body shouldNotContain inside
			}
		}
		// a script that asks for JSON learns no more
		val asJson = browser.request("/failing/badly").header("Accept", "application/json")
		val json = browser.send(asJson, BodyHandlers.ofString()).body()
		for (inside in INSIDES) json shouldNotContain inside
	}

	@Test
	fun `a host name that is not this machine's gets a bare 400`() {
		val answer =
			raw("GET /login HTTP/1.1\r\nHost: evil.example\r\nConnection: close\r\n\r\n")

		answer.lineSequence().first() shouldContain "400"
		answer shouldNotContain "xception"
		answer shouldNotContain "untrusted"
		answer shouldNotContain "Tomcat"
	}

	/** What a request with the cookie of [session] gets. */
	private fun statusWith(session: String): Int {
		val cookie = "Cookie: greedy-session=$session"
		val answer = raw("GET /no-such-page HTTP/1.1\r\nHost: 127.0.0.1\r\n$cookie\r\nConnection: close\r\n\r\n")
		return answer.split(' ')[1].toInt()
	}

	/** The answer to a request written by hand. */
	private fun raw(request: String): String =
		Socket("127.0.0.1", port).use { socket ->
			socket.getOutputStream().write(request.toByteArray())
			socket.getInputStream().readAllBytes().decodeToString()
		}

	companion object {
		/** What no answer may hold: traces of the inside, or a text without a translation. */
		private val INSIDES = listOf("xception", "secret detail", "org.kduda", "not-found", "??")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}
