package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.GreedyProperties
import org.springframework.stereotype.Component
import java.security.SecureRandom

/** What a password must be, and temporary ones that meet it. */
@Component
class PasswordRules(
	properties: GreedyProperties,
) {
	private val minimum = properties.accounts.minPasswordLength
	private val random = SecureRandom()

	/** Why [password] is refused, or null when it may be used. */
	fun problem(password: String): AccountProblem? =
		when {
			password.codePointCount(0, password.length) < minimum -> PasswordTooShort(minimum)
			isTooLong(password) -> PasswordTooLong
			else -> null
		}

	/** Letters and digits nobody confuses when reading them out: no `0`, `O`, `1`, `l` or `I`. */
	fun temporary(): String =
		String(CharArray(maxOf(TEMPORARY_LENGTH, minimum)) { ALPHABET[random.nextInt(ALPHABET.length)] })

	companion object {
		private const val TEMPORARY_LENGTH = 16
		private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
		private const val BCRYPT_BYTES = 72

		/** Whether bcrypt would look at a part of [password] only. */
		fun isTooLong(password: String): Boolean = password.toByteArray().size > BCRYPT_BYTES
	}
}
