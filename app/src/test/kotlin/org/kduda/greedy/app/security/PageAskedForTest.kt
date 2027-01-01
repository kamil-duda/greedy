package org.kduda.greedy.app.security

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockHttpSession

class PageAskedForTest {
	private val pages = PageAskedFor()
	private val session = MockHttpSession()

	private fun ask(
		path: String,
		query: String? = null,
		method: String = "GET",
		header: Pair<String, String> = "Accept" to "text/html",
	) {
		val request = MockHttpServletRequest(method, path).apply { queryString = query }
		request.addHeader(header.first, header.second)
		request.setSession(session)
		pages.saveRequest(request, MockHttpServletResponse())
	}

	private fun remembered(): String? {
		val login = MockHttpServletRequest("POST", "/login").also { it.setSession(session) }
		return pages.getRequest(login, MockHttpServletResponse())?.redirectUrl
	}

	@Test
	fun `the last page asked for is remembered once, with what its address says`() {
		ask("/files/1")
		ask("/results/2", "sort=length&text=%C5%BC")

		remembered() shouldBe "/results/2?sort=length&text=%C5%BC"
		remembered() shouldBe null
	}

	@Test
	fun `only pages are remembered, not what a script or a browser asks for by itself`() {
		ask("/favicon.ico")
		ask("/")
		ask("/filesystem")
		ask("/files/1/delete", method = "POST")
		ask("/results/1", header = "HX-Request" to "true")

		remembered() shouldBe null
		session.attributeNames.toList() shouldBe emptyList()
	}

	@Test
	fun `a session keeps nothing but a short address, whatever a stranger sends`() {
		ask("/files", "a".repeat(7000))
		session.attributeNames.toList() shouldBe emptyList()

		ask("/files", "a".repeat(1000), header = "X-Large" to "b".repeat(7000))
		session.attributeNames.toList().map { session.getAttribute(it) } shouldBe listOf("/files?" + "a".repeat(1000))
	}

	@Test
	fun `nothing is remembered where there is no session, and none is made to look`() {
		val request = MockHttpServletRequest("POST", "/login")

		pages.getRequest(request, MockHttpServletResponse()) shouldBe null
		pages.removeRequest(request, MockHttpServletResponse())
		pages.getMatchingRequest(request, MockHttpServletResponse()) shouldBe null
		request.getSession(false) shouldBe null
	}
}
