package org.kduda.greedy.app.security

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.accounts.AccountRepository
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Looks at the account behind a session on every request. Once the user was disabled or deleted, or has another role or
 * password than at the login, the session ends and the request goes on as one without a login. While the password is a
 * temporary one, only changing it, logging out and what strangers may do work.
 */
class AccountFilter(
	private val accounts: AccountRepository,
) : OncePerRequestFilter() {
	override fun doFilterInternal(
		request: HttpServletRequest,
		response: HttpServletResponse,
		filterChain: FilterChain,
	) {
		val user = SecurityContextHolder.getContext().authentication?.principal as? SignedIn
		val account = user?.let { accounts.find(it.id) }
		val same = account != null && account.isActive && account.credentialsVersion == user.credentialsVersion
		when {
			user == null -> Unit
			!same || account.role != user.role -> end(request)
			account.mustChangePassword -> request.setAttribute(MUST_CHANGE, true)
		}
		if (request.getAttribute(MUST_CHANGE) == null || worksWithTemporaryPassword(request.requestURI)) {
			filterChain.doFilter(request, response)
		} else if (Refusals.isScript(request)) {
			response.status = HttpServletResponse.SC_FORBIDDEN
		} else {
			response.sendRedirect(PASSWORD)
		}
	}

	private fun worksWithTemporaryPassword(path: String) = path in WITH_TEMPORARY_PASSWORD || path.startsWith(ASSETS)

	@Suppress("SwallowedException") // two requests of the session at the same time: the other one has ended it
	private fun end(request: HttpServletRequest) {
		try {
			request.getSession(false)?.invalidate()
		} catch (_: IllegalStateException) {
			logger.debug("The session has ended already")
		}
		SecurityContextHolder.clearContext()
	}

	companion object {
		const val PASSWORD = "/account/password"

		/** Where the styles and scripts are, the same for everyone. */
		const val ASSETS = "/assets/"

		/** Where the look of the pages is chosen, by strangers too. */
		const val SETTINGS = "/settings"

		/** Set on the request while the user has a temporary password; the page explains itself with it. */
		const val MUST_CHANGE = "mustChangePassword"
		private val WITH_TEMPORARY_PASSWORD = setOf(PASSWORD, SETTINGS, "/logout")
	}
}
