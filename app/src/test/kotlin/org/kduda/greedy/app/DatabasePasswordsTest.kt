package org.kduda.greedy.app

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class DatabasePasswordsTest {
	private val good = "0123456789abcdefABCDEF"

	@Test
	fun `16 or more letters and digits pass`() {
		DatabasePasswords.check(mapOf("appPassword" to good, "sparkPassword" to "a".repeat(16)))
	}

	@ParameterizedTest
	@ValueSource(strings = ["", "abc'd", "fifteen-chars15", "123456789012345", "1234567890123456 ", "pässwordpässword"])
	fun `anything else stops the startup, naming the property and not the value`(password: String) {
		val failure =
			shouldThrow<IllegalArgumentException> {
				DatabasePasswords.check(mapOf("appPassword" to good, "sparkPassword" to password))
			}
		failure.message shouldContain "spring.flyway.placeholders.sparkPassword (GREEDY_SPARK_DB_PASSWORD)"
		if (password.isNotEmpty()) failure.message shouldNotContain password
	}

	@Test
	fun `a missing placeholder stops the startup too`() {
		shouldThrow<IllegalArgumentException> {
			DatabasePasswords.check(
				mapOf("sparkPassword" to good),
			)
		}.message shouldContain
			"spring.flyway.placeholders.appPassword"
	}
}
