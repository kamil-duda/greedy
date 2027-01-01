package org.kduda.greedy.app.security

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.domain.SecurityLog
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.security.web.csrf.CsrfException

/**
 * Answers requests that may not go on. Someone without a login is sent to the login page; a script gets 401 instead,
 * for it cannot show one. That includes a form or a chunk whose session has ended, with its CSRF token gone. Someone
 * signed in gets 403.
 */
class Refusals(
	private val security: SecurityLog,
) : AuthenticationEntryPoint,
	AccessDeniedHandler {
	override fun commence(
		request: HttpServletRequest,
		response: HttpServletResponse,
		authException: AuthenticationException,
	) = signInFirst(request, response, LOGIN)

	override fun handle(
		request: HttpServletRequest,
		response: HttpServletResponse,
		accessDeniedException: AccessDeniedException,
	) {
		val user = SecurityContextHolder.getContext().authentication?.principal as? SignedIn
		if (accessDeniedException is CsrfException) {
			security.refusedToken(user?.id, request.method, request.requestURI)
		} else {
			security.notAllowed(user?.id, request.method, request.requestURI)
		}
		if (user != null) {
			response.sendError(HttpServletResponse.SC_FORBIDDEN)
		} else {
			signInFirst(request, response, EXPIRED)
		}
	}

	private fun signInFirst(
		request: HttpServletRequest,
		response: HttpServletResponse,
		page: String,
	) {
		if (isScript(request)) response.status = HttpServletResponse.SC_UNAUTHORIZED else response.sendRedirect(page)
	}

	companion object {
		const val LOGIN = "/login"

		/** The login page after a form whose session, and with it the CSRF token, had ended: the form was not processed. */
		private const val EXPIRED = "$LOGIN?expired"

		/** Whether a script sent the request: an upload, or an htmx one. */
		fun isScript(request: HttpServletRequest): Boolean =
			request.getHeader("HX-Request") == "true" || "${request.requestURI}/".startsWith("/uploads/")
	}
}
