package org.kduda.greedy.app.security

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

/** With three places for sessions: what strangers take does not reach who is signed in. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SessionLimitIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	@Test
	fun `strangers who take every place are refused, and who is signed in goes on`() {
		val user = Browser(port).signIn(TestUsers.withPassword(jdbc, "inside"))

		List(4) { Browser(port).get("/login").status } shouldBe listOf(200, 200, 503, 503)
		// neither do addresses that are kept for after the login, or that do not exist
		for (path in listOf("/files", "/assets/no-such-file", "/no-such-page")) Browser(port).get(path).status shouldBe 503

		user.get("/files").status shouldBe 200
		user.post("/logout").location shouldBe "/login"
		Browser(port).get("/login").status shouldBe 200
	}

	private companion object {
		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
			registry.add("greedy.web.max-sessions") { 3 }
		}
	}
}
