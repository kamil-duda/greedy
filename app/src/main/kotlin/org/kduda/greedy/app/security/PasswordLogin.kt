package org.kduda.greedy.app.security

import org.kduda.greedy.app.accounts.Account
import org.kduda.greedy.app.accounts.PasswordCheck
import org.kduda.greedy.app.domain.SecurityLog
import org.springframework.security.authentication.AuthenticationProvider
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.stereotype.Component

/** Spring Security's login with the app's accounts. Every refusal is the same. */
@Component
class PasswordLogin(
	private val check: PasswordCheck,
	private val security: SecurityLog,
) : AuthenticationProvider {
	override fun authenticate(authentication: Authentication): Authentication {
		val password = authentication.credentials as? String ?: ""
		val account = check.check(authentication.name, password) ?: throw BadCredentialsException("refused")
		security.signedIn(account.id)
		return authenticated(account)
	}

	override fun supports(authentication: Class<*>): Boolean =
		UsernamePasswordAuthenticationToken::class.java.isAssignableFrom(authentication)

	companion object {
		/** The login of [account], as a session keeps it. */
		fun authenticated(account: Account): Authentication =
			authenticated(SignedIn(account.id, account.username, account.role, account.credentialsVersion))

		fun authenticated(user: SignedIn): Authentication =
			UsernamePasswordAuthenticationToken.authenticated(user, null, listOf(SimpleGrantedAuthority("ROLE_${user.role}")))
	}
}
