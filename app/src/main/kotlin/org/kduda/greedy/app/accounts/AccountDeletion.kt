package org.kduda.greedy.app.accounts

import org.kduda.greedy.app.datasets.DatasetDeleted
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.SecurityLog
import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.dao.DataAccessException
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

/**
 * Deletes accounts with all their data. The account is marked at once, which ends its sessions; the data goes in the
 * background, and the account with the last of it. Every step may be repeated, so a restart only delays the rest.
 */
@Service
class AccountDeletion(
	private val accounts: AccountRepository,
	private val leaving: LeavingAccounts,
	private val datasets: DatasetDeletion,
	private val security: SecurityLog,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	/**
	 * Deletes account [id] on behalf of [admin], who has typed its name as [confirmation].
	 *
	 * @throws NotFound when there is no such account
	 * @throws AccountRefused when it is the admin's own, the last admin's, or the name is another
	 */
	fun request(
		admin: OwnerId,
		id: OwnerId,
		confirmation: String,
	) {
		val problem =
			when {
				admin == id -> NotYourself
				(accounts.find(id) ?: throw NotFound()).username != confirmation.trim().lowercase() -> NotConfirmed
				!accounts.markDeleting(id) -> LastAdmin
				else -> null
			}
		if (problem != null) throw AccountRefused(problem)
		security.deletionAsked(admin, id)
		advance(id)
	}

	/** Goes on with every deletion that has not ended: after a restart or a failure, or for a file that came late. */
	@Scheduled(initialDelayString = RECHECK, fixedDelayString = RECHECK)
	fun recheck() = leaving.all().forEach(::advance)

	@EventListener
	fun on(event: DatasetDeleted) = remove(event.owner)

	private fun advance(id: OwnerId) {
		datasets.requestAll(id)
		remove(id)
	}

	private fun remove(id: OwnerId) {
		try {
			if (leaving.remove(id)) security.deleted(id)
		} catch (e: DataAccessException) {
			log.warn("Account {} cannot go yet, which is tried again later", id.value, e)
		}
	}

	private companion object {
		const val RECHECK = "\${greedy.storage.recheck}"
	}
}
