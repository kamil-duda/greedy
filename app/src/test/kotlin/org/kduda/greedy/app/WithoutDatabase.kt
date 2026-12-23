package org.kduda.greedy.app

import io.mockk.mockk
import org.kduda.greedy.app.accounts.FirstAdmin
import org.kduda.greedy.app.datasets.StorageJobs
import org.kduda.greedy.app.runs.RunExecutor
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.context.bean.override.convention.TestBean
import org.springframework.test.web.servlet.MockMvc

/**
 * The whole app but its database: the migrations and the datasource's health check are off, and what reads the database
 * when the app starts is replaced.
 */
@SpringBootTest(properties = ["management.health.db.enabled=false", "spring.flyway.enabled=false"])
@AutoConfigureMockMvc
abstract class WithoutDatabase {
	@Autowired
	protected lateinit var mockMvc: MockMvc

	@TestBean
	protected lateinit var storageJobs: StorageJobs

	@TestBean
	protected lateinit var runExecutor: RunExecutor

	@TestBean
	protected lateinit var firstAdmin: FirstAdmin

	companion object {
		@JvmStatic
		fun storageJobs(): StorageJobs = mockk(relaxed = true)

		@JvmStatic
		fun runExecutor(): RunExecutor = mockk(relaxed = true)

		@JvmStatic
		fun firstAdmin(): FirstAdmin = mockk(relaxed = true)
	}
}
