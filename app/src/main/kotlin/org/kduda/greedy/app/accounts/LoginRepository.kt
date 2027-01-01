package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.time.Duration

/** An account with the hash its password is checked against. */
class Credentials(
	val account: Account,
	val passwordHash: String,
)

/** An attempt to sign in as it was counted: one of [inARow] with a wrong password, unless the password is right. */
class Attempt(
	val inARow: Int,
	/** How long the account is locked from now on, unless the password is right. */
	val lockedFor: Duration?,
)

/** What signing in needs of `users`: the hash, and the count of wrong passwords. */
@Repository
@CoveredByIntegrationTests
class LoginRepository(
	private val jdbc: JdbcTemplate,
	properties: GreedyProperties,
) {
	private val limits = properties.accounts

	fun credentials(username: String): Credentials? =
		jdbc
			.query(
				"select * from users where username = ?",
				{ row, _ -> Credentials(AccountRow.read(row), row.getString("password_hash")) },
				username,
			).singleOrNull()

	/**
	 * Counts an attempt to sign in before its password is checked, so that attempts at the same time are all counted;
	 * [signedIn] takes it back. From the `lockAfter`th in a row on, the account is locked for a while, each time twice as
	 * long. Null when it is locked already: the attempt is refused and not counted.
	 */
	fun countAttempt(id: OwnerId): Attempt? =
		jdbc
			.query(
				"update users set failed_logins = failed_logins + 1, locked_until = case when failed_logins + 1 >= ? " +
					"then now() + make_interval(secs => least(? * power(2, least(failed_logins + 1 - ?, 30)), ?)) end " +
					"where id = ? and (locked_until is null or locked_until <= now()) " +
					"returning failed_logins, ceil(extract(epoch from locked_until - now()))::bigint as locked_for",
				{ row, _ ->
					val seconds = row.getObject("locked_for") as Long?
					Attempt(row.getInt("failed_logins"), seconds?.let(Duration::ofSeconds))
				},
				limits.lockAfter,
				limits.lock.toSeconds().toDouble(),
				limits.lockAfter,
				limits.maxLock.toSeconds().toDouble(),
				id.value,
			).singleOrNull()

	fun signedIn(id: OwnerId) {
		jdbc.update("update users set failed_logins = 0, locked_until = null where id = ?", id.value)
	}
}
