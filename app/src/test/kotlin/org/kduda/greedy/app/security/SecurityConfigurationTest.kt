package org.kduda.greedy.app.security

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.kduda.greedy.app.WithoutDatabase
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.accounts.account
import org.springframework.http.HttpMethod
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.request

class SecurityConfigurationTest : WithoutDatabase() {
	private val ewa by lazy { signedIn(account(2, "ewa")) }

	@Test
	fun `every page forbids what the app does not use`() {
		mockMvc.get("/login").andExpect {
			status { isOk() }
			header {
				string(
					"Content-Security-Policy",
					"default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; " +
						"form-action 'self'; base-uri 'none'; frame-ancestors 'none'",
				)
				string("Referrer-Policy", "same-origin")
				string("X-Content-Type-Options", "nosniff")
				string("X-Frame-Options", "DENY")
				string("Cache-Control", "no-cache, no-store, max-age=0, must-revalidate")
			}
		}
	}

	@Test
	fun `without a login every address leads to the login page, whether it exists or not`() {
		for (path in listOf("/", "/no-such-page", "/admin/users", "/actuator/env", "/error", "/login/x")) {
			mockMvc.get(path).andExpect {
				status { isFound() }
				header { string("Location", "/login") }
			}
		}
	}

	@Test
	fun `scripts get 401 instead of the login page`() {
		mockMvc.get("/uploads/x").andExpect { status { isUnauthorized() } }
		mockMvc.request(HttpMethod.PATCH, "/uploads/x").andExpect {
			status { isUnauthorized() }
			content { string("") }
		}
		mockMvc.get("/") { header("HX-Request", "true") }.andExpect { status { isUnauthorized() } }
	}

	@Test
	fun `an unknown address is not found, an admin's page is refused to others`() {
		mockMvc.get("/no-such-page") { with(ewa) }.andExpect { status { isNotFound() } }
		mockMvc.get("/admin/users") { with(ewa) }.andExpect { status { isForbidden() } }
		mockMvc
			.get("/admin/no-such-page") { with(signedIn(account(1, "admin", Role.ADMIN))) }
			.andExpect { status { isNotFound() } }
	}

	@Test
	fun `a form without its token is refused`() {
		mockMvc.post("/logout") { with(ewa) }.andExpect { status { isForbidden() } }
		mockMvc
			.post("/logout") {
				with(ewa)
				with(csrf().useInvalidToken())
			}.andExpect { status { isForbidden() } }
		mockMvc
			.post("/logout") {
				with(ewa)
				with(csrf())
			}.andExpect { header { string("Location", "/login") } }
	}

	@ParameterizedTest
	@ValueSource(strings = ["evil.example", "localhost.evil.example", "192.168.0.7", "127.0.0.1.nip.io"])
	fun `a request under another host name is refused`(host: String) {
		mockMvc.get("/login") { with { it.apply { serverName = host } } }.andExpect { status { isBadRequest() } }
	}

	@ParameterizedTest
	@ValueSource(strings = ["localhost", "LOCALHOST", "127.0.0.1", "[::1]", "::1"])
	fun `the names of this machine are answered`(host: String) {
		mockMvc.get("/login") { with { it.apply { serverName = host } } }.andExpect { status { isOk() } }
	}

	@Test
	fun `an upload's method is overridden in a POST only, which needs the token`() {
		// Spring itself answers OPTIONS
		for (method in listOf(HttpMethod.GET, HttpMethod.HEAD)) {
			mockMvc
				.request(method, "/uploads/x") {
					with(ewa)
					header("X-HTTP-Method-Override", "DELETE")
				}.andExpect { status { isBadRequest() } }
		}
		mockMvc
			.post("/uploads/x") {
				with(ewa)
				header("X-HTTP-Method-Override", "DELETE")
			}.andExpect { status { isForbidden() } }
	}

	@Test
	fun `styles and scripts are there for everyone, also with a temporary password`() {
		val temporary = signedIn(account(3, "jan").copy(mustChangePassword = true))
		for (file in listOf("app.css", "app.js", "htmx.min.js", "tus.min.js")) {
			mockMvc.get("/assets/$file").andExpect { status { isOk() } }
			mockMvc.get("/assets/$file") { with(temporary) }.andExpect { status { isOk() } }
		}
		mockMvc.post("/assets/app.js") { with(csrf()) }.andExpect { header { string("Location", "/login") } }
		mockMvc.get("/webjars/htmx.org/2.0.11/package.json") { with(ewa) }.andExpect { status { isNotFound() } }
	}

	@Test
	fun `someone signed in has no use for the login page`() {
		mockMvc.get("/login") { with(ewa) }.andExpect { header { string("Location", "/") } }
	}

	@Test
	fun `a failed login is told on the login page`() {
		fun page(path: String) =
			mockMvc
				.get(path)
				.andReturn()
				.response.contentAsString

		("Wrong user name or password." in page("/login?failed")) shouldBe true
		page("/login") shouldNotContain "Wrong user name or password."
	}
}
