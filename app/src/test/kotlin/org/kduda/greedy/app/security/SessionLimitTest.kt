package org.kduda.greedy.app.security

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import jakarta.servlet.http.HttpSessionEvent
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.web.InternalWords
import org.kduda.greedy.app.web.Languages
import org.kduda.greedy.app.web.testMessages
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockHttpSession

class SessionLimitTest {
	private val properties = GreedyProperties(web = GreedyProperties.Web(maxSessions = 2))
	private val limit = SessionLimit(properties, testMessages(), Languages())
	private val sessions = List(2) { MockHttpSession() }

	private fun open(session: MockHttpSession) = limit.sessionCreated(HttpSessionEvent(session))

	private fun answer(
		session: MockHttpSession? = null,
		language: String = "en",
	): MockHttpServletResponse {
		val request = MockHttpServletRequest("GET", "/login")
		if (session != null) request.setSession(session)
		request.addHeader("Accept-Language", language)
		return MockHttpServletResponse().also { limit.doFilter(request, it, MockFilterChain()) }
	}

	@Test
	fun `strangers are let in until there are as many sessions as may be`() {
		open(sessions[0])
		answer().status shouldBe 200

		open(sessions[1])
		val refused = answer()
		refused.status shouldBe 503
		refused.getHeader("Retry-After") shouldBe "600"
		refused.contentAsString shouldContain "Too many people"
		InternalWords.shouldNotBeIn(refused.contentAsString)
		answer(language = "pl").contentAsString shouldContain "Zbyt wiele osób"
	}

	@Test
	fun `who has a session goes on, and one that ends makes room`() {
		sessions.forEach(::open)

		answer(sessions[0]).status shouldBe 200
		answer().status shouldBe 503

		limit.sessionDestroyed(HttpSessionEvent(sessions[1]))
		answer().status shouldBe 200
	}
}
