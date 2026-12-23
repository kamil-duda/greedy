package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.support.TransactionOperations

/** The accounts in `users`; [LoginRepository] is for signing in. */
@Repository
@CoveredByIntegrationTests
class AccountRepository(
	private val jdbc: JdbcTemplate,
	private val transactions: TransactionOperations,
) {
	fun find(id: OwnerId): Account? =
		jdbc.query("select * from users where id = ?", { row, _ -> AccountRow.read(row) }, id.value).singleOrNull()

	/** Every account, by name. */
	fun all(): List<Account> = jdbc.query("select * from users order by username") { row, _ -> AccountRow.read(row) }

	fun hasAdmin(): Boolean =
		jdbc.queryForObject("select exists (select from users where role = 'ADMIN')", Boolean::class.java) == true

	/** A new account, or null when [username] is taken. */
	fun insert(
		username: String,
		passwordHash: String,
		role: Role,
		mustChangePassword: Boolean,
		createdBy: OwnerId?,
	): OwnerId? =
		jdbc
			.query(
				"insert into users (username, password_hash, role, must_change_password, created_by) " +
					"values (?, ?, ?, ?, ?) on conflict (username) do nothing returning id",
				{ row, _ -> OwnerId(row.getLong("id")) },
				username,
				passwordHash,
				role.name,
				mustChangePassword,
				createdBy?.value,
			).singleOrNull()

	/** Sets a temporary password, which ends the open sessions and any lock. False when there is no such account. */
	fun resetPassword(
		id: OwnerId,
		passwordHash: String,
	): Boolean = jdbc.update("$NEW_PASSWORD where id = ? and not deleting", passwordHash, true, id.value) == 1

	/**
	 * Sets the user's own password, which ends the open sessions, and returns the new credentials version. Null, and
	 * nothing changes, when the account is not as it was at [version]: an admin's reset is not overwritten.
	 */
	fun changePassword(
		id: OwnerId,
		version: Int,
		passwordHash: String,
	): Int? =
		jdbc
			.query(
				"$NEW_PASSWORD where id = ? and credentials_version = ? and not disabled and not deleting " +
					"returning credentials_version",
				{ row, _ -> row.getInt(1) },
				passwordHash,
				false,
				id.value,
				version,
			).singleOrNull()

	/** Ends the open sessions. False, and nothing changes, for the last admin who can sign in. */
	fun disable(id: OwnerId): Boolean =
		keepingAnAdmin("update users set disabled = true, credentials_version = credentials_version + 1", id)

	/** Ends the open sessions for good; [LeavingAccounts] has the account from now on. False as for [disable]. */
	fun markDeleting(id: OwnerId): Boolean =
		keepingAnAdmin("update users set deleting = true, credentials_version = credentials_version + 1", id)

	fun enable(id: OwnerId) {
		jdbc.update("update users set disabled = false, failed_logins = 0, locked_until = null where id = ?", id.value)
	}

	/**
	 * Runs [update] on the account, unless that would leave nobody who can manage the accounts. All admins are locked
	 * first: two who disable each other wait for one another.
	 */
	private fun keepingAnAdmin(
		update: String,
		id: OwnerId,
	): Boolean =
		transactions.execute {
			jdbc.query("select id from users where role = 'ADMIN' order by id for update") { _, _ -> }
			jdbc.update(
				"$update where id = ? and (role <> 'ADMIN' or exists (select from users other " +
					"where other.role = 'ADMIN' and not other.disabled and not other.deleting and other.id <> users.id))",
				id.value,
			) == 1
		} == true

	private companion object {
		const val NEW_PASSWORD =
			"update users set password_hash = ?, must_change_password = ?, credentials_version = credentials_version + 1, " +
				"failed_logins = 0, locked_until = null"
	}
}
