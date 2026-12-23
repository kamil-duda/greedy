package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.OwnerId
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service

/** A name with the password the app made up for it, which nobody can look up later. */
data class TemporaryPassword(
	val username: String,
	val password: String,
) {
	override fun toString(): String = "TemporaryPassword(username=$username, password=***)"
}

/**
 * What admins do to accounts, and users to their own. Refusals are [AccountRefused], an unknown account is [NotFound].
 */
@Service
class Accounts(
	private val accounts: AccountRepository,
	private val rules: PasswordRules,
	private val check: PasswordCheck,
	private val encoder: PasswordEncoder,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/** Every account, by name. */
	fun all(): List<Account> = accounts.all()

	/** A new account, whose user must change the password when they first sign in. */
	fun create(
		admin: OwnerId,
		username: String,
		role: Role,
	): TemporaryPassword {
		val name = username.trim().lowercase()
		if (!name.matches(NAME)) throw AccountRefused(BadName)
		val password = rules.temporary()
		val id =
			accounts.insert(name, hash(password), role, mustChangePassword = true, createdBy = admin)
				?: throw AccountRefused(NameTaken)
		log.info("Admin {} created account {} with role {}", admin.value, id.value, role)
		return TemporaryPassword(name, password)
	}

	/** Gives another account a temporary password and ends its sessions. */
	fun resetPassword(
		admin: OwnerId,
		id: OwnerId,
	): TemporaryPassword {
		val account = other(admin, id)
		val password = rules.temporary()
		if (!accounts.resetPassword(id, hash(password))) throw NotFound()
		log.info("Admin {} reset the password of account {}", admin.value, id.value)
		return TemporaryPassword(account.username, password)
	}

	/** Ends the account's sessions and refuses new ones. What the user started goes on. */
	fun disable(
		admin: OwnerId,
		id: OwnerId,
	) {
		other(admin, id)
		if (!accounts.disable(id)) throw AccountRefused(LastAdmin)
		log.info("Admin {} disabled account {}", admin.value, id.value)
	}

	fun enable(
		admin: OwnerId,
		id: OwnerId,
	) {
		other(admin, id)
		accounts.enable(id)
		log.info("Admin {} enabled account {}", admin.value, id.value)
	}

	/**
	 * Sets a user's own password; [current] is checked as at a login. Returns the new credentials version, or null when
	 * the account has changed since [version], which is the session's: the password stays, and the session has ended.
	 */
	fun changePassword(
		id: OwnerId,
		version: Int,
		current: String,
		new: String,
	): Int? {
		val account = existing(id)
		val problem =
			rules.problem(new) ?: when {
				check.check(account.username, current) == null -> WrongPassword
				new == current -> SamePassword
				else -> null
			}
		if (problem != null) throw AccountRefused(problem)
		return accounts.changePassword(id, version, hash(new))?.also { log.info("Account {} changed its password", id.value) }
	}

	/** The account an admin changes, which is never their own. */
	private fun other(
		admin: OwnerId,
		id: OwnerId,
	): Account {
		if (admin == id) throw AccountRefused(NotYourself)
		return existing(id)
	}

	private fun existing(id: OwnerId): Account = accounts.find(id) ?: throw NotFound()

	private fun hash(password: String): String = checkNotNull(encoder.encode(password))

	companion object {
		/** As the check in the schema. */
		val NAME = Regex("[a-z0-9._-]{1,64}")
	}
}
