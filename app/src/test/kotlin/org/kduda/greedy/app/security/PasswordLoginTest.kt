package org.kduda.greedy.app.security

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.accounts.PasswordCheck
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.accounts.account
import org.kduda.greedy.app.domain.SecurityLog
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken

class PasswordLoginTest {
	private val check = mockk<PasswordCheck>()
	private val security = mockk<SecurityLog>(relaxed = true)
	private val login = PasswordLogin(check, security)

	private fun authenticate(
		username: String?,
		password: String?,
	) = login.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, password))

	@Test
	fun `the right name and password make a session of that user, without the password`() {
		every { check.check("admin", "right") } returns account(1, "admin", Role.ADMIN).copy(credentialsVersion = 7)

		val authentication = authenticate("admin", "right")

		authentication.principal shouldBe SignedIn(account(1, "admin").id, "admin", Role.ADMIN, 7)
		(authentication.principal as SignedIn).isAdmin shouldBe true
		SignedIn(account(1, "ewa").id, "ewa", Role.USER, 0).isAdmin shouldBe false
		authentication.credentials shouldBe null
		authentication.authorities.map { it.authority } shouldContainExactly listOf("ROLE_ADMIN")
		verify(exactly = 1) { security.signedIn(account(1, "admin").id) }
	}

	@Test
	fun `a refusal does not say why, nor what was typed`() {
		every { check.check(any(), any()) } returns null

		val message = shouldThrow<BadCredentialsException> { authenticate("secret-typed-as-name", "secret") }.message!!

		message shouldNotContain "secret"
		shouldThrow<BadCredentialsException> { authenticate(null, null) }.message shouldBe message
		verify(exactly = 0) { security.signedIn(any()) }
	}

	@Test
	fun `only names and passwords are checked here`() {
		login.supports(UsernamePasswordAuthenticationToken::class.java) shouldBe true
		login.supports(org.springframework.security.authentication.AnonymousAuthenticationToken::class.java) shouldBe false
	}
}
