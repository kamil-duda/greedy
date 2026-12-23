package org.kduda.greedy.app.accounts

import io.kotest.matchers.collections.shouldBeUnique
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties

class PasswordRulesTest {
	private val rules = PasswordRules(GreedyProperties())

	@Test
	fun `a password has 12 characters at least, counted as people do`() {
		rules.problem("a".repeat(11)) shouldBe PasswordTooShort(12)
		rules.problem("a".repeat(12)) shouldBe null
		rules.problem("😀".repeat(11)) shouldBe PasswordTooShort(12)
		rules.problem("😀".repeat(12)) shouldBe null
	}

	@Test
	fun `a password that bcrypt would cut off is refused`() {
		rules.problem("a".repeat(72)) shouldBe null
		rules.problem("a".repeat(73)) shouldBe PasswordTooLong
		rules.problem("ż".repeat(36)) shouldBe null
		rules.problem("ż".repeat(40)) shouldBe PasswordTooLong
	}

	@Test
	fun `temporary passwords pass the rules, whatever the minimum, and do not repeat`() {
		val passwords = List(1000) { rules.temporary() }

		passwords.shouldBeUnique()
		passwords.forEach {
			it shouldMatch "[A-HJ-NP-Za-km-z2-9]{16}"
			rules.problem(it) shouldBe null
		}
		val strict = PasswordRules(GreedyProperties(accounts = GreedyProperties.Accounts(minPasswordLength = 20)))
		strict.problem(strict.temporary()) shouldBe null
	}
}
