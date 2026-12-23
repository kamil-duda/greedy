package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import jakarta.servlet.http.Cookie
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.kduda.greedy.app.WithoutDatabase
import org.kduda.greedy.app.accounts.account
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

class SettingsControllerTest : WithoutDatabase() {
	private fun choose(
		theme: String,
		request: MockHttpServletRequestDsl.() -> Unit = {},
	) = mockMvc
		.post("/settings") {
			with(csrf())
			param("theme", theme)
			header("Host", "localhost")
			request()
		}.andReturn()
		.response

	private fun login(vararg cookies: Cookie) =
		mockMvc
			.get("/login") { if (cookies.isNotEmpty()) cookie(*cookies) }
			.andReturn()
			.response.contentAsString

	@Test
	fun `a stranger chooses the style, which stays for a year`() {
		val answer = choose("dark")

		answer.status shouldBe 303
		answer.redirectedUrl shouldBe "/"
		answer.getHeader("Set-Cookie")!! shouldContain
			Regex("^theme=dark; Path=/; Max-Age=31536000;.* HttpOnly; SameSite=Lax$")
		login(Cookie("theme", "dark")) shouldContain "data-theme=\"dark\""
	}

	@Test
	fun `without a choice, or with an unknown one, the system decides`() {
		login() shouldNotContain "data-theme"
		login(Cookie("theme", "\"onload=x")) shouldNotContain "data-theme"
		choose("pink").getHeader("Set-Cookie")!! shouldContain "theme=system;"
	}

	@ParameterizedTest
	@CsvSource(
		delimiter = '|',
		nullValues = ["-"],
		value = [
			"-|-|en",
			"de, pl;q=0.8, en;q=0.5|-|pl",
			"pl-PL|-|pl",
			"de, fr|-|en",
			"pl|en|en",
			"en|pl|pl",
			"en|de|en",
		],
	)
	fun `a page speaks the language that was chosen, otherwise the browser's`(
		asked: String?,
		chosen: String?,
		spoken: String,
	) {
		val page =
			mockMvc
				.get("/login") {
					if (asked != null) header("Accept-Language", asked)
					if (chosen != null) cookie(Cookie("language", chosen))
				}.andReturn()
				.response.contentAsString

		page shouldContain "lang=\"$spoken\""
		page shouldContain "<h1>${if (spoken == "pl") "Zaloguj się" else "Log in"}</h1>"
	}

	@Test
	fun `a stranger chooses the language, which stays for a year`() {
		val answer =
			mockMvc
				.post("/settings") {
					with(csrf())
					param("language", "pl")
				}.andReturn()
				.response

		answer.getHeaders("Set-Cookie").single() shouldContain Regex("^language=pl; Path=/; Max-Age=31536000;")
	}

	@Test
	fun `it needs a token, and works with a temporary password`() {
		mockMvc.post("/settings") { param("theme", "dark") }.andExpect { redirectedUrl("/login?expired") }

		val temporary = signedIn(account(3, "jan").copy(mustChangePassword = true))
		choose("dark") { with(temporary) }.redirectedUrl shouldBe "/"
	}

	@ParameterizedTest
	@CsvSource(
		"http://localhost/files/x?format=a%20b,/files/x?format=a%20b",
		"http://localhost/login?expired,/login?expired",
		"http://localhost,/",
		"http://localhost//evil.example/x,/",
		"http://evil.example/files/x,/",
		"https://localhost@evil.example/x,/",
		"not an address,/",
	)
	fun `it leads back to the page it was chosen on, of this app only`(
		before: String,
		next: String,
	) {
		choose("light") { header("Referer", before) }.redirectedUrl shouldBe next
	}
}
