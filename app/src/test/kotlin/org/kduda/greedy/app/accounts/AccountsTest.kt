package org.kduda.greedy.app.accounts

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifySequence
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.SecurityLog
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder

class AccountsTest {
	private val repository = mockk<AccountRepository>(relaxed = true)
	private val check = mockk<PasswordCheck>()
	private val rules = PasswordRules(GreedyProperties())
	private val encoder = BCryptPasswordEncoder(4)
	private val security = mockk<SecurityLog>(relaxed = true)
	private val accounts = Accounts(repository, rules, check, encoder, security)
	private val admin = OwnerId(1)
	private val ewa = account(2, "ewa").also { every { repository.find(it.id) } returns it }

	private fun refusal(block: () -> Unit) = shouldThrow<AccountRefused>(block).problem

	@Test
	fun `a new account gets a temporary password that has to be changed`() {
		val hash = slot<String>()
		every { repository.insert("jan.k", capture(hash), Role.USER, true, admin) } returns OwnerId(3)

		val created = accounts.create(admin, " Jan.K ", Role.USER)

		created.username shouldBe "jan.k"
		rules.problem(created.password) shouldBe null
		encoder.matches(created.password, hash.captured) shouldBe true
		created.toString() shouldNotContain created.password
	}

	@ParameterizedTest
	@ValueSource(strings = ["", " ", "a b", "ewa@example.com", "zażółć", "a\nb"])
	fun `a name with other characters is refused`(name: String) {
		refusal { accounts.create(admin, name, Role.USER) } shouldBe BadName
	}

	@Test
	fun `a name longer than 64 characters or taken is refused`() {
		refusal { accounts.create(admin, "a".repeat(65), Role.USER) } shouldBe BadName

		every { repository.insert(any(), any(), any(), any(), any()) } returns null
		refusal { accounts.create(admin, "ewa", Role.USER) } shouldBe NameTaken
	}

	@Test
	fun `a reset password is a temporary one`() {
		val hash = slot<String>()
		every { repository.resetPassword(ewa.id, capture(hash)) } returns true

		val reset = accounts.resetPassword(admin, ewa.id)

		reset.username shouldBe "ewa"
		encoder.matches(reset.password, hash.captured) shouldBe true
	}

	@Test
	fun `admins do nothing to their own account here`() {
		refusal { accounts.resetPassword(admin, admin) } shouldBe NotYourself
		refusal { accounts.disable(admin, admin) } shouldBe NotYourself
		refusal { accounts.enable(admin, admin) } shouldBe NotYourself
	}

	@Test
	fun `an account that does not exist, or goes meanwhile, is not found`() {
		every { repository.find(OwnerId(9)) } returns null
		every { repository.resetPassword(ewa.id, any()) } returns false

		shouldThrow<NotFound> { accounts.resetPassword(admin, OwnerId(9)) }
		shouldThrow<NotFound> { accounts.disable(admin, OwnerId(9)) }
		shouldThrow<NotFound> { accounts.enable(admin, OwnerId(9)) }
		shouldThrow<NotFound> { accounts.changePassword(OwnerId(9), 0, "x", NEW) }
		shouldThrow<NotFound> { accounts.resetPassword(admin, ewa.id) }
	}

	@Test
	fun `the last admin who can sign in is not disabled`() {
		every { repository.disable(ewa.id) } returns false
		refusal { accounts.disable(admin, ewa.id) } shouldBe LastAdmin

		every { repository.disable(ewa.id) } returns true
		accounts.disable(admin, ewa.id)
		accounts.enable(admin, ewa.id)
		verify { repository.enable(ewa.id) }
	}

	@Test
	fun `users change their password with the current one`() {
		every { check.check("ewa", CURRENT) } returns ewa
		every { check.check("ewa", neq(CURRENT)) } returns null
		every { repository.changePassword(ewa.id, 4, any()) } returns 5

		accounts.changePassword(ewa.id, 4, CURRENT, NEW) shouldBe 5

		refusal { accounts.changePassword(ewa.id, 4, "wrong", NEW) } shouldBe WrongPassword
		refusal { accounts.changePassword(ewa.id, 4, CURRENT, CURRENT) } shouldBe SamePassword
		refusal { accounts.changePassword(ewa.id, 4, CURRENT, "short") } shouldBe PasswordTooShort(12)
		refusal { accounts.changePassword(ewa.id, 4, CURRENT, "ż".repeat(40)) } shouldBe PasswordTooLong
		verify(exactly = 1) { repository.changePassword(any(), any(), any()) }
	}

	@Test
	fun `a password that an admin has reset meanwhile stays the admin's`() {
		every { check.check("ewa", CURRENT) } returns ewa
		every { repository.changePassword(ewa.id, 4, any()) } returns null

		accounts.changePassword(ewa.id, 4, CURRENT, NEW) shouldBe null
	}

	@Test
	fun `what was done to an account is logged, and what was refused is not`() {
		every { repository.insert("jan", any(), Role.ADMIN, true, admin) } returns OwnerId(3)
		every { repository.resetPassword(ewa.id, any()) } returns true
		every { repository.disable(ewa.id) } returnsMany listOf(false, true)
		every { check.check("ewa", CURRENT) } returns ewa
		every { repository.changePassword(ewa.id, 4, any()) } returnsMany listOf(null, 5)

		accounts.create(admin, "jan", Role.ADMIN)
		accounts.resetPassword(admin, ewa.id)
		refusal { accounts.disable(admin, ewa.id) }
		accounts.disable(admin, ewa.id)
		accounts.enable(admin, ewa.id)
		repeat(2) { accounts.changePassword(ewa.id, 4, CURRENT, NEW) }

		verifySequence {
			security.created(admin, OwnerId(3), "ADMIN")
			security.passwordReset(admin, ewa.id)
			security.disabled(admin, ewa.id)
			security.enabled(admin, ewa.id)
			security.passwordChanged(ewa.id)
		}
	}

	@Test
	fun `the list is the repository's`() {
		every { repository.all() } returns listOf(ewa)
		accounts.all() shouldBe listOf(ewa)
	}

	private companion object {
		const val CURRENT = "current password"
		const val NEW = "another password"
	}
}
