package org.kduda.greedy.app.web

import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.security.SignedIn
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.ModelAttribute

/**
 * What the services throw, as a status. The error page says it in words (`error.html`); anything unforeseen is a 500
 * whose details are in the log only.
 */
@ControllerAdvice
class Problems {
	@ExceptionHandler(NotFound::class)
	fun notFound(response: HttpServletResponse) = response.sendError(HttpServletResponse.SC_NOT_FOUND)

	@ExceptionHandler(NotReady::class)
	fun notReady(response: HttpServletResponse) = response.sendError(HttpServletResponse.SC_CONFLICT)
}

/** The user, for the header that all pages share. */
@ControllerAdvice
class CurrentUser {
	@ModelAttribute("user")
	fun user(
		@AuthenticationPrincipal user: SignedIn?,
	): SignedIn? = user
}
