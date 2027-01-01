package org.kduda.greedy.app.accounts

import io.kotest.matchers.shouldBe
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import io.mockk.verifySequence
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.domain.SecurityLog
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import java.time.Duration

class PasswordCheckTest {
	private val logins = mockk<LoginRepository>(relaxed = true)
	private val encoder = spyk(BCryptPasswordEncoder(4))
	private val security = mockk<SecurityLog>(relaxed = true)
	private val check = PasswordCheck(logins, encoder, security)
	private val ewa = account(1, "ewa")

	private fun stored(
		account: Account,
		password: String,
		attempt: Attempt? = Attempt(1, null),
	) {
		every { logins.credentials(account.username) } returns
			Credentials(account, BCryptPasswordEncoder(4).encode(password)!!)
		every { logins.countAttempt(account.id) } returns attempt
	}

	@Test
	fun `the right password opens the account, however the name is written, and clears the count`() {
		stored(ewa, "correct horse")

		check.check("Ewa", "correct horse") shouldBe ewa

		verify(exactly = 1) { logins.signedIn(ewa.id) }
		// a login says so itself, and a change of the password is none
		verify { security wasNot Called }
	}

	@Test
	fun `the right password after a lock has ended is no news of a lock`() {
		stored(ewa, "correct horse", Attempt(6, Duration.ofMinutes(2)))

		check.check("ewa", "correct horse") shouldBe ewa

		verify { security wasNot Called }
	}

	@Test
	fun `a wrong password is counted`() {
		stored(ewa, "correct horse")

		check.check("ewa", "Correct horse") shouldBe null

		verify(exactly = 1) { logins.countAttempt(ewa.id) }
		verify(exactly = 0) { logins.signedIn(any()) }
		verifySequence { security.wrongPassword(ewa.id, 1, null) }
	}

	@Test
	fun `a wrong password that locks the account says for how long`() {
		stored(ewa, "correct horse", Attempt(5, Duration.ofMinutes(1)))

		check.check("ewa", "x") shouldBe null

		verifySequence { security.wrongPassword(ewa.id, 5, Duration.ofMinutes(1)) }
	}

	@Test
	fun `a locked account refuses the right password`() {
		stored(ewa, "correct horse", attempt = null)

		check.check("ewa", "correct horse") shouldBe null

		verify(exactly = 0) { logins.signedIn(any()) }
		verifySequence { security.refusedLocked(ewa.id) }
	}

	@Test
	fun `a disabled account and one being deleted refuse the right password`() {
		for (gone in listOf(ewa.copy(disabled = true), ewa.copy(deleting = true))) {
			stored(gone, "correct horse")
			check.check("ewa", "correct horse") shouldBe null
		}
		verify(exactly = 2) { security.refusedDisabled(ewa.id) }
		check.check("ewa", "x") shouldBe null
		verify(exactly = 1) { security.wrongPassword(ewa.id, 1, null) }
	}

	@Test
	fun `every refusal checks one hash, so that none is faster`() {
		every { logins.credentials("nobody-here") } returns null
		check.check("nobody-here", "x")
		verify(exactly = 1) { encoder.matches("x", any()) }
		verifySequence { security.unknownName() }

		stored(ewa, "correct horse", attempt = null)
		check.check("ewa", "y")
		verify(exactly = 1) { encoder.matches("y", any()) }
	}

	@Test
	fun `a password that only begins like the right one is wrong, however long`() {
		val longest = "ż".repeat(36)
		stored(ewa, longest)

		check.check("ewa", longest) shouldBe ewa
		// bcrypt itself looks at the first 72 bytes only
		encoder.matches(longest + "x", BCryptPasswordEncoder(4).encode(longest)) shouldBe true
		check.check("ewa", longest + "x") shouldBe null
		check.check("ewa", "ż".repeat(100)) shouldBe null
	}
}
