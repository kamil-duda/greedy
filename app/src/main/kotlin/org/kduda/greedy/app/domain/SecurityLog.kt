package org.kduda.greedy.app.domain

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Duration

/**
 * Who signed in, what admins did to accounts, and which requests were refused: lines of the app's log under the name
 * `security`, so that they can be told from the rest. Accounts are named by their id. What somebody typed is never
 * repeated: a name that has no account may be a password in the wrong field.
 *
 * A stranger who is sent to the login page is not here, because every visit begins so. Neither is what is not found:
 * the app does not find out whether it belongs to somebody else.
 */
@Component
@Suppress("TooManyFunctions") // one for each thing worth a line
class SecurityLog {
	private val log = LoggerFactory.getLogger("security")

	fun signedIn(account: OwnerId) = log.info("Account {} signed in", account.value)

	fun signedOut(account: OwnerId) = log.info("Account {} signed out", account.value)

	/** At a login or where a user changes the password; [lockedFor] when it was one too many. */
	fun wrongPassword(
		account: OwnerId,
		inARow: Int,
		lockedFor: Duration?,
	) {
		val lock = lockedFor?.let { ", locked for ${it.toSeconds()} s" }.orEmpty()
		log.warn("Account {}: wrong password, {} in a row{}", account.value, inARow, lock)
	}

	fun refusedLocked(account: OwnerId) = log.warn("Account {}: refused, it is locked", account.value)

	/** The password was right. */
	fun refusedDisabled(account: OwnerId) = log.warn("Account {}: refused, it is disabled", account.value)

	fun unknownName() = log.warn("Refused a name that has no account")

	fun created(
		admin: OwnerId,
		account: OwnerId,
		role: String,
	) = log.info("Admin {} created account {} with role {}", admin.value, account.value, role)

	fun passwordReset(
		admin: OwnerId,
		account: OwnerId,
	) = log.info("Admin {} reset the password of account {}", admin.value, account.value)

	fun disabled(
		admin: OwnerId,
		account: OwnerId,
	) = log.info("Admin {} disabled account {}", admin.value, account.value)

	fun enabled(
		admin: OwnerId,
		account: OwnerId,
	) = log.info("Admin {} enabled account {}", admin.value, account.value)

	fun deletionAsked(
		admin: OwnerId,
		account: OwnerId,
	) = log.info("Admin {} deletes account {} with its data", admin.value, account.value)

	fun deleted(account: OwnerId) = log.info("Account {} is gone", account.value)

	fun passwordChanged(account: OwnerId) = log.info("Account {} changed its password", account.value)

	/** A form without the token of its session: from another site, a script, or a page that was open for too long. */
	fun refusedToken(
		account: OwnerId?,
		method: String,
		path: String,
	) = log.warn("{}: refused {} {}, the form has no valid token", name(account), method, shortened(path))

	fun notAllowed(
		account: OwnerId?,
		method: String,
		path: String,
	) = log.warn("{}: refused {} {}, only for admins", name(account), method, shortened(path))

	/** A request that was refused before anybody looked at who sends it. */
	fun refusedAddress(isHostForeign: Boolean) =
		if (isHostForeign) {
			log.warn("Refused a request: the host name is not one of GREEDY_ALLOWED_HOSTS")
		} else {
			log.warn("Refused a request: address, header or method not allowed")
		}

	private fun name(account: OwnerId?) = if (account == null) "A stranger" else "Account ${account.value}"

	/** As it was sent, in percent encoding, so without line breaks. */
	private fun shortened(path: String) = if (path.length <= LONGEST_PATH) path else path.take(LONGEST_PATH) + "…"

	private companion object {
		const val LONGEST_PATH = 200
	}
}
