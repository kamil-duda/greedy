package org.kduda.greedy.app.security

import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.domain.OwnerId
import java.io.Serializable

/** The user of a session, as the account was at the login. Controllers take the owner of all data from here. */
data class SignedIn(
	val id: OwnerId,
	val username: String,
	val role: Role,
	val credentialsVersion: Int,
) : Serializable {
	val isAdmin: Boolean get() = role == Role.ADMIN

	private companion object {
		const val serialVersionUID = 1L
	}
}
