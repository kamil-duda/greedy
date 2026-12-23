package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.WithoutDatabase
import org.kduda.greedy.app.accounts.AccountDeletion
import org.kduda.greedy.app.accounts.AccountProblem
import org.kduda.greedy.app.accounts.AccountRefused
import org.kduda.greedy.app.accounts.Accounts
import org.kduda.greedy.app.accounts.BadName
import org.kduda.greedy.app.accounts.LastAdmin
import org.kduda.greedy.app.accounts.NameTaken
import org.kduda.greedy.app.accounts.NotConfirmed
import org.kduda.greedy.app.accounts.NotYourself
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.accounts.TemporaryPassword
import org.kduda.greedy.app.accounts.account
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.bean.override.convention.TestBean
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

class UserControllerTest : WithoutDatabase() {
	@TestBean
	private lateinit var accounts: Accounts

	@TestBean
	private lateinit var deletion: AccountDeletion

	private val admin = account(1, "admin", Role.ADMIN)
	private val ewa = OwnerId(2)

	@BeforeEach
	fun forgetCalls() = clearMocks(accounts)

	private fun send(
		path: String,
		vararg params: Pair<String, String>,
	): MvcResult =
		mockMvc
			.post("/admin/users$path") {
				with(signedIn(admin))
				with(csrf())
				params.forEach { (name, value) -> param(name, value) }
			}.andReturn()

	/** The list as it looks after [sent] redirected to it. */
	private fun next(sent: MvcResult): String {
		sent.response.status shouldBe 303
		sent.response.redirectedUrl shouldBe "/admin/users"
		return mockMvc
			.get("/admin/users") {
				with(signedIn(admin))
				sent.flashMap.forEach { (name, value) -> flashAttr(name, value) }
			}.andReturn()
			.response.contentAsString
	}

	private fun MockHttpServletResponse.rows() =
		Regex("<tr id=\"user-(\\d+)\">(.*?)</tr>", RegexOption.DOT_MATCHES_ALL)
			.findAll(contentAsString)
			.associate { it.groupValues[1].toLong() to it.groupValues[2] }

	@Test
	fun `the list tells who has an account, with which role and in which state`() {
		every { accounts.all() } returns
			listOf(
				admin,
				account(2, "ewa").copy(mustChangePassword = true),
				account(3, "jan").copy(disabled = true, mustChangePassword = true),
				account(4, "ola").copy(deleting = true, disabled = true),
				account(5, "piotr"),
			)

		val rows =
			mockMvc
				.get("/admin/users") { with(signedIn(admin)) }
				.andReturn()
				.response
				.rows()

		rows.keys shouldBe setOf(1L, 2L, 3L, 4L, 5L)
		rows.getValue(1) shouldContain "Administrator"
		rows.getValue(2) shouldContain "Temporary password"
		rows.getValue(3) shouldContain "Disabled"
		rows.getValue(4) shouldContain "Being deleted"
		rows.getValue(5) shouldContain "Active"
		rows.getValue(5) shouldContain "1970-01-01"

		// what can be done with each
		fun actions(id: Long) =
			Regex("action=\"/admin/users/$id/(\\w+)\"").findAll(rows.getValue(id)).map { it.groupValues[1] }.toSet()
		actions(1) shouldBe emptySet()
		actions(2) shouldBe setOf("password", "disable", "delete")
		actions(3) shouldBe setOf("password", "enable", "delete")
		actions(4) shouldBe emptySet()
	}

	@Test
	fun `a new user's password is shown on the next page, and only there`() {
		every { accounts.create(admin.id, "ewa", Role.USER) } returns TemporaryPassword("ewa", "Made1Up2Password")

		val page = next(send("", "username" to "ewa", "role" to "USER"))

		page shouldContain "Made1Up2Password"
		page shouldContain "ewa"
		mockMvc
			.get("/admin/users") { with(signedIn(admin)) }
			.andReturn()
			.response.contentAsString shouldNotContain "Made1Up2Password"
	}

	@Test
	fun `a reset password is shown like a new one`() {
		every { accounts.resetPassword(admin.id, ewa) } returns TemporaryPassword("ewa", "Another1Password")

		next(send("/2/password")) shouldContain "Another1Password"
	}

	@Test
	fun `accounts are disabled and enabled`() {
		next(send("/2/disable"))
		next(send("/2/enable"))

		verify { accounts.disable(admin.id, ewa) }
		verify { accounts.enable(admin.id, ewa) }
	}

	@Test
	fun `a user is deleted after the name was typed`() {
		every { deletion.request(admin.id, ewa, "jan") } throws AccountRefused(NotConfirmed)

		next(send("/2/delete", "confirmation" to "ewa"))
		next(send("/2/delete", "confirmation" to "jan")) shouldContain "Nothing was deleted"
		send("/2/delete").response.status shouldBe 400

		verify { deletion.request(admin.id, ewa, "ewa") }
	}

	@Test
	fun `every refusal is told on the next page`() {
		val sentences =
			mapOf<AccountProblem, String>(
				BadName to "letters a to z",
				NameTaken to "There is already a user with this name",
				NotYourself to "your own account",
				LastAdmin to "the only administrator",
			)
		for ((problem, sentence) in sentences) {
			every { accounts.create(any(), any(), any()) } throws AccountRefused(problem)
			next(send("", "username" to "x", "role" to "ADMIN")) shouldContain sentence
		}
	}

	@Test
	fun `an account that is not there is not found, a request that is not complete is a bad one`() {
		every { accounts.disable(admin.id, OwnerId(99)) } throws NotFound()

		send("/99/disable").response.status shouldBe 404
		send("/x/disable").response.status shouldBe 400
		send("", "username" to "ewa").response.status shouldBe 400
		send("", "username" to "ewa", "role" to "KING").response.status shouldBe 400
		send("", "role" to "USER").response.status shouldBe 400
	}

	companion object {
		@JvmStatic
		fun accounts(): Accounts = mockk(relaxed = true)

		@JvmStatic
		fun deletion(): AccountDeletion = mockk(relaxed = true)
	}
}
