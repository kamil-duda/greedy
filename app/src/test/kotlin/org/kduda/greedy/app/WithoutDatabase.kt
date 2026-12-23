package org.kduda.greedy.app

import io.mockk.every
import io.mockk.mockk
import org.kduda.greedy.app.accounts.Account
import org.kduda.greedy.app.accounts.AccountRepository
import org.kduda.greedy.app.accounts.FirstAdmin
import org.kduda.greedy.app.accounts.LeavingAccounts
import org.kduda.greedy.app.datasets.StorageJobs
import org.kduda.greedy.app.runs.RunQueue
import org.kduda.greedy.app.security.PasswordLogin
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication
import org.springframework.test.context.bean.override.convention.TestBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.RequestPostProcessor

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
	protected lateinit var runQueue: RunQueue

	@TestBean
	protected lateinit var firstAdmin: FirstAdmin

	@TestBean
	protected lateinit var leavingAccounts: LeavingAccounts

	/** Knows whoever is [signedIn], as they were at the login. */
	@TestBean
	protected lateinit var accountRepository: AccountRepository

	/** A request in a session of [account]. */
	protected fun signedIn(account: Account): RequestPostProcessor {
		every { accountRepository.find(account.id) } returns account
		return authentication(PasswordLogin.authenticated(account))
	}

	companion object {
		@JvmStatic
		fun storageJobs(): StorageJobs = mockk(relaxed = true)

		@JvmStatic
		fun runQueue(): RunQueue = mockk(relaxed = true)

		@JvmStatic
		fun firstAdmin(): FirstAdmin = mockk(relaxed = true)

		@JvmStatic
		fun leavingAccounts(): LeavingAccounts = mockk(relaxed = true)

		@JvmStatic
		fun accountRepository(): AccountRepository = mockk(relaxed = true)
	}
}
