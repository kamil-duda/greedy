package org.kduda.greedy.app

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.accounts.FirstAdmin
import org.kduda.greedy.app.datasets.StorageJobs
import org.kduda.greedy.app.runs.RunExecutor
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.web.server.context.WebServerInitializedEvent
import org.springframework.context.annotation.Import
import org.springframework.context.event.EventListener
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.bean.override.convention.TestBean

/** What a stopped app left is taken up before the server is there to start anything new. Runs without a database. */
@SpringBootTest(
	webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
	properties = ["management.health.db.enabled=false", "spring.flyway.enabled=false"],
)
@Import(StartupRecoveryTest.Server::class)
@DirtiesContext
class StartupRecoveryTest {
	@Suppress("UnusedPrivateProperty")
	@TestBean
	private lateinit var storageJobs: StorageJobs

	@Suppress("UnusedPrivateProperty")
	@TestBean
	private lateinit var runExecutor: RunExecutor

	@Suppress("UnusedPrivateProperty")
	@TestBean
	private lateinit var firstAdmin: FirstAdmin

	class Server {
		@EventListener(WebServerInitializedEvent::class)
		fun started() {
			order += "server"
		}
	}

	@Test
	fun `there is an admin, runs are recovered, then datasets, then the server starts`() {
		order shouldBe listOf("admin", "runs", "datasets", "server")
	}

	companion object {
		private val order = mutableListOf<String>()

		@JvmStatic
		fun firstAdmin(): FirstAdmin = mockk(relaxed = true) { every { ensure() } answers { order.add("admin") } }

		@JvmStatic
		fun storageJobs(): StorageJobs = mockk(relaxed = true) { every { recover() } answers { order.add("datasets") } }

		@JvmStatic
		fun runExecutor(): RunExecutor = mockk(relaxed = true) { every { recover() } answers { order.add("runs") } }
	}
}
