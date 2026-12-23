package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.domain.OwnerId
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component

/** Checks a name and a password. Whoever asks learns only whether both are right. */
@Component
class PasswordCheck(
	private val logins: LoginRepository,
	private val encoder: PasswordEncoder,
) {
	private val log = LoggerFactory.getLogger(javaClass)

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
		val counted = credentials != null && logins.countAttempt(credentials.account.id)
		// always checked, so that every refusal takes as long
		val matches = encoder.matches(password, credentials?.passwordHash ?: nobody) && !PasswordRules.isTooLong(password)
		val account = credentials?.account?.takeIf { matches }
		if (account != null && counted) logins.signedIn(account.id)
		return account?.takeIf { counted && it.isActive }.also { log(credentials?.account?.id, it != null) }
	}

	/** Not the name of an account that does not exist: it may be a password typed into the wrong field. */
	private fun log(
		id: OwnerId?,
		accepted: Boolean,
	) = when {
		id == null -> log.info("Refused a name that has no account")
		accepted -> log.info("Accepted the password of account {}", id.value)
		else -> log.info("Refused account {}: wrong password, locked or disabled", id.value)
	}
}
