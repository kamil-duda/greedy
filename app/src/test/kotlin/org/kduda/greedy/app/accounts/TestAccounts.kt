package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.domain.OwnerId
import java.time.Instant

/** An active account that has chosen its password. */
fun account(
	id: Long,
	username: String,
	role: Role = Role.USER,
) = Account(
	id = OwnerId(id),
	username = username,
	role = role,
	mustChangePassword = false,
	disabled = false,
	deleting = false,
	credentialsVersion = 0,
	createdAt = Instant.EPOCH,
)
