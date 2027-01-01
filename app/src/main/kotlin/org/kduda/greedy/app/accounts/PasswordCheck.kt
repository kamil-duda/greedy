package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.domain.SecurityLog
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component

/** Checks a name and a password. Whoever asks learns only whether both are right. */
@Component
class PasswordCheck(
	private val logins: LoginRepository,
	private val encoder: PasswordEncoder,
	private val security: SecurityLog,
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
		val credentials = username.lowercase().takeIf { it.matches(Accounts.NAME) }?.let(logins::credentials)
		val attempt = credentials?.let { logins.countAttempt(it.account.id) }
		// always checked, so that every refusal takes as long
		val matches = encoder.matches(password, credentials?.passwordHash ?: nobody) && !PasswordRules.isTooLong(password)
		if (credentials == null) {
			security.unknownName()
			return null
		}
		return accepted(credentials.account, attempt, matches)
	}

	private fun accepted(
		account: Account,
		attempt: Attempt?,
		matches: Boolean,
	): Account? {
		if (attempt != null && matches) logins.signedIn(account.id)
		when {
			attempt == null -> security.refusedLocked(account.id)
			!matches -> security.wrongPassword(account.id, attempt.inARow, attempt.lockedFor)
			!account.isActive -> security.refusedDisabled(account.id)
			else -> return account
		}
		return null
	}
}
