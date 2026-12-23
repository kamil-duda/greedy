package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

/** An admin manages accounts over HTTP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UserAdminIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val admin by lazy { TestUsers.withPassword(jdbc, "boss", Role.ADMIN) }
	private val browser by lazy { Browser(port).signIn(admin) }

	private fun id(username: String) =
		jdbc.queryForObject("select id from users where username = ?", Long::class.java, username)!!

	/** The temporary password on the page. */
	private fun password(page: String) = Regex("<code[^>]*>([A-Za-z0-9]{16})</code>").find(page)!!.groupValues[1]

	@Test
	fun `a new user signs in with the password shown once, and has to change it`() {
		val name = "ewa-${System.nanoTime()}"
		browser.get("/admin/users")

		browser.post("/admin/users", "username" to " ${name.uppercase()} ", "role" to "USER").location shouldBe "/admin/users"

		val password = password(browser.get("/admin/users").body)
		browser.get("/admin/users").body shouldNotContain password
		val ewa = Browser(port)
		ewa.signIn(name, password).location shouldBe "/"
		ewa.get("/no-such-page").location shouldBe "/account/password"
		ewa.get("/admin/users").location shouldBe "/account/password"
	}

	@Test
	fun `a reset, a disabled and an enabled account`() {
		val ewa = TestUsers.withPassword(jdbc, "managed")
		val session = Browser(port).signIn(ewa)
		val path = "/admin/users/${ewa.id.value}"

		browser.get("/admin/users")
		browser.post("$path/password").status shouldBe 303
		val password = password(browser.get("/admin/users").body)
		session.get("/account/password").location shouldBe "/login"

		browser.post("$path/disable").status shouldBe 303
		Browser(port).signIn(ewa.username, password).location shouldBe "/login?failed"
		browser.post("$path/enable").status shouldBe 303
		Browser(port).signIn(ewa.username, password).location shouldBe "/"
	}

	@Test
	fun `a taken name and the admin's own account are refused with a sentence`() {
		val ewa = TestUsers.withPassword(jdbc, "taken")
		browser.get("/admin/users")

		browser.post("/admin/users", "username" to ewa.username, "role" to "ADMIN").status shouldBe 303
		browser.get("/admin/users").body shouldContain "There is already a user with this name"
		browser.post("/admin/users/${admin.id.value}/disable").status shouldBe 303
		browser.get("/admin/users").body shouldContain "your own account"
	}

	@Test
	fun `a user who is no admin gets the same refusal everywhere`() {
		val ewa = Browser(port).signIn(TestUsers.withPassword(jdbc, "curious"))
		val refusals =
			listOf(
				ewa.get("/admin/users"),
				ewa.get("/admin/no-such-page"),
				ewa.post("/admin/users", "username" to "x", "role" to "ADMIN"),
				ewa.post("/admin/users/${admin.id.value}/disable"),
				ewa.post("/admin/users/${Long.MAX_VALUE}/disable"),
			)

		refusals.map { it.status }.toSet() shouldBe setOf(403)
		for (refusal in refusals) refusal.text shouldBe refusals.first().text
		id(admin.username) shouldBe admin.id.value
		browser.get("/admin/users").status shouldBe 200
	}

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}
