package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.GreedyProperties
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component

/** The admin a new installation starts with, from the settings. */
@Component
class FirstAdmin(
	private val accounts: AccountRepository,
	private val logins: LoginRepository,
	private val rules: PasswordRules,
	private val encoder: PasswordEncoder,
	properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val username = properties.accounts.adminUsername.lowercase()
	private val password = properties.accounts.adminPassword

	/** Creates the first admin when there is none, and warns for as long as its password is the default one. */
	fun ensure() {
		if (!accounts.hasAdmin()) create()
		val hash = logins.credentials(username)?.passwordHash
		if (hash != null && encoder.matches(GreedyProperties.Accounts.DEFAULT_ADMIN, hash)) {
			log.warn("Account {} still has the default password: sign in and change it", username)
		}
	}

	private fun create() {
		require(username.matches(Accounts.NAME)) { "GREEDY_ADMIN_USERNAME must match ${Accounts.NAME}" }
		val problem = rules.problem(password).takeUnless { password == GreedyProperties.Accounts.DEFAULT_ADMIN }
		require(problem == null) {
			"GREEDY_ADMIN_PASSWORD is not accepted: ${problem?.code} ${problem?.args.orEmpty().joinToString()}".trim()
		}
		val hash = checkNotNull(encoder.encode(password))
		accounts.insert(username, hash, Role.ADMIN, mustChangePassword = false, createdBy = null)
		log.info("Created the first admin account, {}", username)
	}
}
