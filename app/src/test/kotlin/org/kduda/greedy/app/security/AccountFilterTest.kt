package org.kduda.greedy.app.security

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import jakarta.servlet.FilterChain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.kduda.greedy.app.accounts.Account
import org.kduda.greedy.app.accounts.AccountRepository
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.accounts.account
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockHttpSession
import org.springframework.security.core.context.SecurityContextHolder

class AccountFilterTest {
	private val accounts = mockk<AccountRepository>()
	private val filter = AccountFilter(accounts)
	private val ewa = account(2, "ewa")
	private val session = MockHttpSession()

	/** Who the rest of the app sees, or null when the request did not get there. */
	private var seen: Any? = null
	private val chain =
		FilterChain { _, _ ->
			seen =
				SecurityContextHolder.getContext().authentication?.principal ?: "nobody"
		}

	@AfterEach
	fun clear() = SecurityContextHolder.clearContext()

	/** Sends a request in a session of [ewa], whose account is now [current]. */
	private fun request(
		current: Account?,
		path: String = "/",
		method: String = "GET",
		script: Boolean = false,
	): MockHttpServletResponse {
		every { accounts.find(ewa.id) } returns current
		SecurityContextHolder.getContext().authentication = PasswordLogin.authenticated(ewa)
		val request = MockHttpServletRequest(method, path)
		request.setSession(session)
		if (script) request.addHeader("HX-Request", "true")
		return MockHttpServletResponse().also { filter.doFilter(request, it, chain) }
	}

	@Test
	fun `a session goes on while the account is as it was at the login`() {
		request(ewa)

		seen shouldBe SignedIn(ewa.id, "ewa", Role.USER, 0)
		session.isInvalid shouldBe false
	}

	@Test
	fun `any change that ends sessions ends this one, and the request goes on as a stranger's`() {
		val changes =
			listOf(
				null,
				ewa.copy(disabled = true),
				ewa.copy(deleting = true),
				ewa.copy(credentialsVersion = 1),
				ewa.copy(role = Role.ADMIN),
			)
		for (current in changes) {
			val session = MockHttpSession()
			every { accounts.find(ewa.id) } returns current
			SecurityContextHolder.getContext().authentication = PasswordLogin.authenticated(ewa)
			val request = MockHttpServletRequest("GET", "/").apply { setSession(session) }

			filter.doFilter(request, MockHttpServletResponse(), chain)

			session.isInvalid shouldBe true
			seen shouldBe "nobody"
		}
	}

	@Test
	fun `a stranger's request asks for no account`() {
		filter.doFilter(MockHttpServletRequest("GET", "/"), MockHttpServletResponse(), chain)

		seen shouldBe "nobody"
	}

	@ParameterizedTest
	@ValueSource(strings = ["/", "/files/x", "/admin/users", "/account", "/account/password/x", "/no-such-page"])
	fun `with a temporary password every page leads to the one that changes it`(path: String) {
		val response = request(ewa.copy(mustChangePassword = true), path)

		response.redirectedUrl shouldBe "/account/password"
		seen shouldBe null
	}

	@Test
	fun `with a temporary password scripts are refused, changing it and logging out are not`() {
		val temporary = ewa.copy(mustChangePassword = true)
		request(temporary, "/uploads", "POST").status shouldBe 403
		request(temporary, "/", script = true).status shouldBe 403
		seen shouldBe null

		for ((method, path) in listOf("GET" to "/account/password", "POST" to "/account/password", "POST" to "/logout")) {
			seen = null
			request(temporary, path, method).status shouldBe 200
			(seen is SignedIn) shouldBe true
		}
	}
}
