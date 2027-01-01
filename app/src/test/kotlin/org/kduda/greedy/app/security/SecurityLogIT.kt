package org.kduda.greedy.app.security

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.securityLines
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.Socket

/** What a visit to the running app leaves in the security log. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SecurityLogIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private fun raw(request: String) =
		Socket("127.0.0.1", port).use { socket ->
			socket.getOutputStream().write(request.replace("\n", "\r\n").toByteArray())
			socket.getInputStream().readAllBytes()
		}

	@Test
	fun `a visit is told in a line each, and no line has a secret`() {
		val ewa = TestUsers.withPassword(jdbc, "log")
		val id = ewa.id.value
		val browser = Browser(port)
		val sessions = mutableListOf<String?>()
		val tokens = mutableListOf<String>()

		val lines =
			securityLines {
				// asking for a page before the login is how every visit begins
				Browser(port).get("/files").location shouldBe "/login"
				browser.signIn(ewa.username, "a wrong password")
				browser.signIn("typed-into-the-wrong-field", "x")
				browser.signIn(ewa)
				sessions += browser.session
				tokens += browser.token
				browser.get("/admin/users").status shouldBe 403
				browser.directly("POST", "/settings", "theme=dark").status shouldBe 303
				browser.token = "not the token"
				browser.directly("POST", "/settings", "theme=dark").status shouldBe 403
				browser.get("/files")
				browser.post("/logout").location shouldBe "/login"
				Browser(port).post("/login", "username" to ewa.username, "password" to ewa.password)
				raw("GET /login HTTP/1.1\nHost: evil.example\nConnection: close\n\n")
				raw("GET /a;b HTTP/1.1\nHost: 127.0.0.1\nConnection: close\n\n")
			}

		lines shouldBe
			listOf(
				"WARN Account $id: wrong password, 1 in a row",
				"WARN Refused a name that has no account",
				"INFO Account $id signed in",
				"WARN Account $id: refused GET /admin/users, only for admins",
				"WARN Account $id: refused POST /settings, the form has no valid token",
				"INFO Account $id signed out",
				"WARN A stranger: refused POST /login, the form has no valid token",
				"WARN Refused a request: the host name is not one of GREEDY_ALLOWED_HOSTS",
				"WARN Refused a request: address, header or method not allowed",
			)
		val secrets = listOf(ewa.password, "a wrong password", "typed-into", "evil.example", "not the token", ewa.username)
		for (secret in secrets + sessions.filterNotNull() + tokens) lines.joinToString("\n") shouldNotContain secret
	}

	@Test
	fun `a lock can be told from a wrong password, and ends with the right one`() {
		val ewa = TestUsers.withPassword(jdbc, "locked")
		val id = ewa.id.value
		val browser = Browser(port)

		securityLines {
			repeat(5) { browser.signIn(ewa.username, "wrong") }
			browser.signIn(ewa.username, ewa.password).location shouldBe "/login?failed"
			jdbc.update("update users set locked_until = now() where id = ?", id)
			browser.signIn(ewa)
		} shouldBe
			(1..4).map { "WARN Account $id: wrong password, $it in a row" } +
			listOf(
				"WARN Account $id: wrong password, 5 in a row, locked for 60 s",
				"WARN Account $id: refused, it is locked",
				"INFO Account $id signed in",
			)
	}

	private companion object {
		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}
