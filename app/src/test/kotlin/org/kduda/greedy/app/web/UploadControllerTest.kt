package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.datasets.UploadService
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.security.SignedIn
import org.springframework.context.support.ResourceBundleMessageSource
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse

class UploadControllerTest {
	private val uploads = mockk<UploadService>(relaxed = true)
	private val messages = ResourceBundleMessageSource().apply { setBasename("messages") }
	private val controller = UploadController(uploads, Texts(messages))
	private val ewa = SignedIn(OwnerId(2), "ewa", Role.USER, 0)

	private fun answer(
		method: String,
		override: String? = null,
	): Int {
		val request = MockHttpServletRequest(method, "/uploads/x")
		if (override != null) request.addHeader("X-HTTP-Method-Override", override)
		return MockHttpServletResponse().also { controller.upload(request, it, ewa) }.status
	}

	@Test
	fun `an upload belongs to who is signed in`() {
		answer("PATCH") shouldBe 200
		answer("POST", override = "PATCH") shouldBe 200

		verify(exactly = 2) { uploads.process(any(), any(), ewa.id) }
	}

	@Test
	fun `an upload over a limit is refused with a sentence`() {
		every { uploads.process(any(), any(), any()) } throws LimitReached(Limit.STORAGE, "10 GB")
		val response = MockHttpServletResponse()

		controller.upload(MockHttpServletRequest("POST", "/uploads"), response, ewa)

		response.status shouldBe 413
		response.contentType shouldBe "text/plain;charset=UTF-8"
		response.contentAsString shouldContain "10 GB"
	}

	@Test
	fun `a method hidden in a request that needs no token is refused`() {
		answer("GET", override = "DELETE") shouldBe 400
		answer("HEAD", override = "PATCH") shouldBe 400

		verify(exactly = 0) { uploads.process(any(), any(), any()) }
	}
}
