package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository

/** The accounts that are being deleted. */
@Repository
@CoveredByIntegrationTests
class LeavingAccounts(
	private val jdbc: JdbcTemplate,
) {
	fun all(): List<OwnerId> =
		jdbc.query("select id from users where deleting order by id") { row, _ -> OwnerId(row.getLong(1)) }

	/** Deletes the account once none of its data is left; false until then, and for an account that is to stay. */
	fun remove(id: OwnerId): Boolean =
		jdbc.update(
			"delete from users where id = ? and deleting " +
				"and not exists (select from datasets where owner_id = users.id) " +
				"and not exists (select from runs where owner_id = users.id)",
			id.value,
		) == 1
}
