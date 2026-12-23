package org.kduda.greedy.app.security

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.stereotype.Component

/** The session of a request, for controllers that change who it belongs to. */
@Component
class Sessions {
	private val contexts = HttpSessionSecurityContextRepository()

	/** Goes on with this session, under a new id, as [user]. */
	fun renew(
		user: SignedIn,
		request: HttpServletRequest,
		response: HttpServletResponse,
	) {
		request.session
		request.changeSessionId()
		val context = SecurityContextHolder.createEmptyContext()
		context.authentication = PasswordLogin.authenticated(user)
		SecurityContextHolder.setContext(context)
		contexts.saveContext(context, request, response)
	}
}
