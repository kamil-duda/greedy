package org.kduda.greedy.app

import org.junit.jupiter.api.Test
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.client.RestTestClient

/**
 * The whole application on a real port, its schema migrated and its datasource connected as the app's own database
 * role: health is up (database included).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApplicationIT {
	@LocalServerPort
	private var port: Int = 0

	private val client by lazy { RestTestClient.bindToServer().baseUrl("http://127.0.0.1:$port").build() }

	@Test
	fun `health is up and shows only the status`() {
		client
			.get()
			.uri("/actuator/health")
			.exchange()
			.expectStatus()
			.isOk
			.expectBody()
			.json("""{"status":"UP"}""", JsonCompareMode.STRICT)
	}

	@Test
	fun `nothing else is served without a login`() {
		client
			.get()
			.uri("/actuator/env")
			.exchange()
			.expectStatus()
			.isFound
			.expectHeader()
			.valueMatches("Location", "http://127.0.0.1:\\d+/login")
	}

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}
