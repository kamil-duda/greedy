package org.kduda.greedy.app.security

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.access.AccessDeniedHandler

/**
 * Answers requests that may not go on. Someone without a login is sent to the login page; a script gets 401 instead,
 * for it cannot show one. That includes a form or a chunk whose session has ended, with its CSRF token gone. Someone
 * signed in gets 403.
 */
class Refusals :
	AuthenticationEntryPoint,
	AccessDeniedHandler {
	override fun commence(
		request: HttpServletRequest,
		response: HttpServletResponse,
		authException: AuthenticationException,
	) = signInFirst(request, response)

	override fun handle(
		request: HttpServletRequest,
		response: HttpServletResponse,
		accessDeniedException: AccessDeniedException,
	) {
		val user = SecurityContextHolder.getContext().authentication?.principal
		if (user is SignedIn) response.sendError(HttpServletResponse.SC_FORBIDDEN) else signInFirst(request, response)
	}

	private fun signInFirst(
		request: HttpServletRequest,
		response: HttpServletResponse,
	) {
		if (isScript(request)) response.status = HttpServletResponse.SC_UNAUTHORIZED else response.sendRedirect(LOGIN)
	}

	companion object {
		const val LOGIN = "/login"

		/** Whether a script sent the request: an upload, or an htmx one. */
		fun isScript(request: HttpServletRequest): Boolean =
			request.getHeader("HX-Request") == "true" || "${request.requestURI}/".startsWith("/uploads/")
	}
}
