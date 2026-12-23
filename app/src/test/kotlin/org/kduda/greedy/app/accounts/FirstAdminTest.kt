package org.kduda.greedy.app.accounts

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder

@ExtendWith(OutputCaptureExtension::class)
class FirstAdminTest {
	private val accounts = mockk<AccountRepository>()
	private val logins = mockk<LoginRepository>()
	private val encoder = BCryptPasswordEncoder(4)

	private fun firstAdmin(settings: GreedyProperties.Accounts = GreedyProperties.Accounts()): FirstAdmin {
		val properties = GreedyProperties(accounts = settings)
		return FirstAdmin(accounts, logins, PasswordRules(properties), encoder, properties)
	}

	private fun stored(
		username: String,
		password: String,
	) {
		every { logins.credentials(username) } returns
			Credentials(account(1, username, Role.ADMIN), encoder.encode(password)!!)
	}

	private fun CapturedOutput.warnings() = out.lines().filter { "WARN" in it }

	@Test
	fun `a new installation gets admin with password admin, and a warning at every start`(output: CapturedOutput) {
		val hash = slot<String>()
		every { accounts.hasAdmin() } returnsMany listOf(false, true)
		every { accounts.insert("admin", capture(hash), Role.ADMIN, false, null) } returns OwnerId(1)
		stored("admin", "admin")

		firstAdmin().ensure()
		firstAdmin().ensure()

		encoder.matches("admin", hash.captured) shouldBe true
		verify(exactly = 1) { accounts.insert(any(), any(), any(), any(), any()) }
		output.warnings() shouldHaveSize 2
		output.warnings().first() shouldContain "default password"
	}

	@Test
	fun `name and password come from the settings, and then nothing warns`(output: CapturedOutput) {
		every { accounts.hasAdmin() } returns false
		every { accounts.insert("root.user", any(), Role.ADMIN, false, null) } returns OwnerId(1)
		stored("root.user", "a long password")

		firstAdmin(GreedyProperties.Accounts(adminUsername = "Root.User", adminPassword = "a long password")).ensure()

		verify(exactly = 1) { accounts.insert("root.user", any(), Role.ADMIN, false, null) }
		output.warnings().shouldBeEmpty()
	}

	@Test
	fun `an admin who is there already is left alone`() {
		every { accounts.hasAdmin() } returns true
		every { logins.credentials("admin") } returns null

		firstAdmin().ensure()

		verify(exactly = 0) { accounts.insert(any(), any(), any(), any(), any()) }
	}

	@Test
	fun `a password or a name that is not accepted stops the start, naming the setting and not the password`() {
		every { accounts.hasAdmin() } returns false

		val password =
			shouldThrow<IllegalArgumentException> { firstAdmin(GreedyProperties.Accounts(adminPassword = "sesame")).ensure() }
		password.message shouldContain "GREEDY_ADMIN_PASSWORD"
		password.message shouldContain "password-too-short"
		password.message shouldNotContain "sesame"

		val name =
			shouldThrow<IllegalArgumentException> { firstAdmin(GreedyProperties.Accounts(adminUsername = "a b")).ensure() }
		name.message shouldContain "GREEDY_ADMIN_USERNAME"
	}
}
