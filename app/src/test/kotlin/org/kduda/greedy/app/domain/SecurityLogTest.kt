package org.kduda.greedy.app.domain

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.securityLines
import java.time.Duration

class SecurityLogTest {
	private val security = SecurityLog()
	private val ewa = OwnerId(7)
	private val admin = OwnerId(1)

	@Test
	fun `logins, locks and refusals say which account it was`() {
		securityLines {
			security.signedIn(ewa)
			security.signedOut(ewa)
			security.wrongPassword(ewa, inARow = 3, lockedFor = null)
			security.wrongPassword(ewa, inARow = 5, lockedFor = Duration.ofMinutes(1))
			security.refusedLocked(ewa)
			security.refusedDisabled(ewa)
			security.unknownName()
		} shouldBe
			listOf(
				"INFO Account 7 signed in",
				"INFO Account 7 signed out",
				"WARN Account 7: wrong password, 3 in a row",
				"WARN Account 7: wrong password, 5 in a row, locked for 60 s",
				"WARN Account 7: refused, it is locked",
				"WARN Account 7: refused, it is disabled",
				"WARN Refused a name that has no account",
			)
	}

	@Test
	fun `changes to accounts say who made them`() {
		securityLines {
			security.created(admin, ewa, "USER")
			security.passwordReset(admin, ewa)
			security.disabled(admin, ewa)
			security.enabled(admin, ewa)
			security.deletionAsked(admin, ewa)
			security.deleted(ewa)
			security.passwordChanged(ewa)
		} shouldBe
			listOf(
				"INFO Admin 1 created account 7 with role USER",
				"INFO Admin 1 reset the password of account 7",
				"INFO Admin 1 disabled account 7",
				"INFO Admin 1 enabled account 7",
				"INFO Admin 1 deletes account 7 with its data",
				"INFO Account 7 is gone",
				"INFO Account 7 changed its password",
			)
	}

	@Test
	fun `refused requests say what was asked for, but not at any length, and not what host it was`() {
		securityLines {
			security.refusedToken(ewa, "POST", "/settings")
			security.refusedToken(null, "POST", "/login")
			security.notAllowed(ewa, "GET", "/admin/" + "a".repeat(300))
			security.refusedAddress(isHostForeign = true)
			security.refusedAddress(isHostForeign = false)
		} shouldBe
			listOf(
				"WARN Account 7: refused POST /settings, the form has no valid token",
				"WARN A stranger: refused POST /login, the form has no valid token",
				"WARN Account 7: refused GET /admin/" + "a".repeat(193) + "…, only for admins",
				"WARN Refused a request: the host name is not one of GREEDY_ALLOWED_HOSTS",
				"WARN Refused a request: address, header or method not allowed",
			)
	}
}
