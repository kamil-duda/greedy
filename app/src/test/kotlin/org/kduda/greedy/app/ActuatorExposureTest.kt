package org.kduda.greedy.app

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.accounts.account
import org.kduda.greedy.app.security.signedIn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.get

/**
 * The app serves health only, without details, and listens on localhost only (`ApplicationIT` checks health with
 * PostgreSQL).
 */
class ActuatorExposureTest : WithoutDatabase() {
	@Autowired
	private lateinit var environment: Environment

	@Test
	fun `health is up and shows only the status, to anyone`() {
		mockMvc.get("/actuator/health").andExpect {
			status { isOk() }
			content { json("""{"status":"UP"}""", JsonCompareMode.STRICT) }
		}
	}

	@ParameterizedTest
	@ValueSource(
		strings = [
			"/actuator",
			"/actuator/env",
			"/actuator/heapdump",
			"/actuator/shutdown",
			"/actuator/info",
			"/actuator/mappings",
			"/actuator/health/diskSpace",
			"/actuator/health/liveness",
			"/actuator/health/readiness",
		],
	)
	fun `no other actuator endpoint is served, not even to an admin`(path: String) {
		mockMvc.get(path) { with(signedIn(account(1, "admin", Role.ADMIN))) }.andExpect { status { isNotFound() } }
	}

	@Test
	fun `the server binds to localhost only`() {
		environment.getProperty("server.address") shouldBe "127.0.0.1"
	}
}
