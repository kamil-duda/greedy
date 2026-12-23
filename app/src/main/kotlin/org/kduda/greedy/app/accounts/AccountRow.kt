package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.OwnerId
import java.sql.ResultSet

/** A row of `users` as an [Account]. */
@CoveredByIntegrationTests
internal object AccountRow {
	fun read(row: ResultSet) =
		Account(
			id = OwnerId(row.getLong("id")),
			username = row.getString("username"),
			role = Role.valueOf(row.getString("role")),
			mustChangePassword = row.getBoolean("must_change_password"),
			disabled = row.getBoolean("disabled"),
			deleting = row.getBoolean("deleting"),
			credentialsVersion = row.getInt("credentials_version"),
			createdAt = row.getTimestamp("created_at").toInstant(),
		)
}
