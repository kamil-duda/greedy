package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.WithoutDatabase
import org.kduda.greedy.app.accounts.AccountProblem
import org.kduda.greedy.app.accounts.AccountRefused
import org.kduda.greedy.app.accounts.Accounts
import org.kduda.greedy.app.accounts.PasswordTooLong
import org.kduda.greedy.app.accounts.PasswordTooShort
import org.kduda.greedy.app.accounts.SamePassword
import org.kduda.greedy.app.accounts.WrongPassword
import org.kduda.greedy.app.accounts.account
import org.kduda.greedy.app.security.SignedIn
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.bean.override.convention.TestBean
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

class PasswordControllerTest : WithoutDatabase() {
	@TestBean
	private lateinit var accounts: Accounts

	private val ewa = account(2, "ewa")

	private fun change(
		current: String = "current password",
		new: String = "another password",
		repeated: String = new,
	) = mockMvc
		.post("/account/password") {
			with(signedIn(ewa))
			with(csrf())
			param("current", current)
			param("new", new)
			param("repeated", repeated)
		}.andReturn()

	private fun refused(problem: AccountProblem): MockHttpServletResponse {
		every { accounts.changePassword(ewa.id, 0, any(), any()) } throws AccountRefused(problem)
		return change().response
	}

	@Test
	fun `the page asks for the current password and twice for the new one`() {
		val page = mockMvc.get("/account/password") { with(signedIn(ewa)) }.andReturn().response

		page.status shouldBe 200
		for (field in listOf("current", "new", "repeated")) page.contentAsString shouldContain "name=\"$field\""
	}

	@Test
	fun `after the change this session goes on, with the new version`() {
		every { accounts.changePassword(ewa.id, 0, "current password", "another password") } returns 4

		val result = change()

		result.response.redirectedUrl shouldBe "/"
		val context = result.request.session.getAttribute("SPRING_SECURITY_CONTEXT") as SecurityContext
		(context.authentication!!.principal as SignedIn).credentialsVersion shouldBe 4
	}

	@Test
	fun `a session that an admin's reset has ended is not renewed`() {
		every { accounts.changePassword(ewa.id, 0, any(), any()) } returns null

		val result = change()

		result.response.redirectedUrl shouldBe "/"
		val context = result.request.session.getAttribute("SPRING_SECURITY_CONTEXT") as SecurityContext
		(context.authentication!!.principal as SignedIn).credentialsVersion shouldBe 0
	}

	@Test
	fun `every refusal is told on the page`() {
		val sentences =
			mapOf(
				WrongPassword to "The current password is not right",
				SamePassword to "The new password is the current one",
				PasswordTooShort(12) to "at least 12 characters",
				PasswordTooLong to "too long",
			)
		for ((problem, sentence) in sentences) {
			val response = refused(problem)
			response.status shouldBe 422
			response.contentAsString shouldContain sentence
		}
	}

	@Test
	fun `a new password repeated differently is not set`() {
		val response = change(new = "typed once", repeated = "typed twice").response

		response.status shouldBe 422
		response.contentAsString shouldContain "The two new passwords are not the same"
		verify(exactly = 0) { accounts.changePassword(any(), any(), any(), "typed once") }
	}

	@Test
	fun `a form without its fields is a bad request`() {
		mockMvc
			.post("/account/password") {
				with(signedIn(ewa))
				with(csrf())
				param("current", "current password")
			}.andExpect { status { isBadRequest() } }
	}

	companion object {
		@JvmStatic
		fun accounts(): Accounts = mockk(relaxed = true)
	}
}
