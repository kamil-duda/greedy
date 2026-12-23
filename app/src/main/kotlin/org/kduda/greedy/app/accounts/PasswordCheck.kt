package org.kduda.greedy.app.accounts

import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component

/** Checks a name and a password. Whoever asks learns only whether both are right. */
@Component
class PasswordCheck(
	private val logins: LoginRepository,
	private val encoder: PasswordEncoder,
) {
	/** A hash like the others, for names nobody has: checking it takes as long. */
	private val nobody = checkNotNull(encoder.encode("nobody"))

	/**
	 * The active account that [username] and [password] open, or null. A wrong password counts towards the lock of the
	 * account; while it is locked even the right one is refused.
	 */
	fun check(
		username: String,
		password: String,
	): Account? {
		val credentials = logins.credentials(username.lowercase())
		val counted = credentials != null && logins.countAttempt(credentials.account.id)
		// always checked, so that every refusal takes as long
		val matches = encoder.matches(password, credentials?.passwordHash ?: nobody) && !PasswordRules.isTooLong(password)
		if (credentials == null || !counted || !matches) return null
		logins.signedIn(credentials.account.id)
		return credentials.account.takeIf { it.isActive }
	}
}
