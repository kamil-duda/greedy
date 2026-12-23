package org.kduda.greedy.app.security

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.accounts.AccountRepository
import org.kduda.greedy.app.datasets.TusTestClient
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

/** Open sessions end with the next request once the account says so. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SessionEndIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	@Autowired
	private lateinit var accounts: AccountRepository

	private fun open(user: TestUser) = Browser(port).signIn(user)

	private fun Browser.changePassword(
		current: String,
		new: String,
	) = apply { get("/account/password") }.post("/account/password", "current" to current, "new" to new, "repeated" to new)

	/** Whether the session still opens pages. */
	private fun Browser.isOpen() = get("/account/password").status == 200

	@Test
	fun `a new password ends the user's other sessions, and not this one`() {
		val ewa = TestUsers.withPassword(jdbc, "sessions")
		val here = open(ewa)
		val elsewhere = open(ewa)
		val before = here.session

		here.changePassword(ewa.password, NEW).location shouldBe "/"

		here.isOpen() shouldBe true
		here.session shouldNotBe before
		elsewhere.get("/account/password").location shouldBe "/login"
		Browser(port).signIn(ewa.username, ewa.password).location shouldBe "/login?failed"
		Browser(port).signIn(ewa.username, NEW).location shouldBe "/"
	}

	@Test
	fun `a reset, a disabled and a deleted account end the sessions, the one of an upload too`() {
		val ends =
			listOf<(TestUser) -> Unit>(
				{ accounts.setPassword(it.id, "-", mustChangePassword = true) },
				{ accounts.disable(it.id) },
				{ jdbc.update("update users set deleting = true where id = ?", it.id.value) },
				{ jdbc.update("delete from users where id = ?", it.id.value) },
			)
		for (end in ends) {
			val user = TestUsers.withPassword(jdbc, "ended")
			val page = open(user)
			val upload = open(user)

			end(user)

			TusTestClient(upload).create(10, "x.csv").statusCode() shouldBe TusTestClient.UNAUTHORIZED
			page.get("/account/password").location shouldBe "/login"
			page.session shouldNotBe null
		}
	}

	@Test
	fun `a temporary password has to be changed before anything else`() {
		val new = TestUsers.withPassword(jdbc, "temporary", mustChangePassword = true)
		val browser = open(new)

		browser.get("/no-such-page").location shouldBe "/account/password"
		browser.get("/account/password").status shouldBe 200
		TusTestClient(browser).create(10, "x.csv").statusCode() shouldBe 403

		browser.changePassword(new.password, NEW).location shouldBe "/"
		browser.get("/no-such-page").status shouldBe 404
	}

	@Test
	fun `guessing the current password in an open session is counted as at a login`() {
		val ewa = TestUsers.withPassword(jdbc, "guessing")
		val browser = open(ewa)

		repeat(5) { browser.changePassword("wrong", NEW).status shouldBe 422 }

		browser.changePassword(ewa.password, NEW).status shouldBe 422
		Browser(port).signIn(ewa.username, ewa.password).location shouldBe "/login?failed"
	}

	companion object {
		private const val NEW = "a password of my own"

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}
