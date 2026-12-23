package org.kduda.greedy.app.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.export.FormatUnavailable
import org.kduda.greedy.app.security.SignedIn
import org.springframework.http.HttpHeaders
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.ModelAttribute

/**
 * What the services throw, as a status. The error page says it in words (`error.html`); anything unforeseen is a 500
 * whose details are in the log only.
 */
@ControllerAdvice
class Problems(
	private val texts: Texts,
) {
	@ExceptionHandler(NotFound::class)
	fun notFound(response: HttpServletResponse) = response.sendError(HttpServletResponse.SC_NOT_FOUND)

	@ExceptionHandler(NotReady::class)
	fun notReady(response: HttpServletResponse) = response.sendError(HttpServletResponse.SC_CONFLICT)

	@ExceptionHandler(FormatUnavailable::class)
	fun unavailable(
		refusal: FormatUnavailable,
		request: HttpServletRequest,
		response: HttpServletResponse,
	) {
		request.setAttribute(SENTENCE, texts.of(refusal))
		response.sendError(HttpServletResponse.SC_CONFLICT)
	}

	/** Too many downloads at once: those of others end soon. */
	@ExceptionHandler(LimitReached::class)
	fun busy(
		refusal: LimitReached,
		request: HttpServletRequest,
		response: HttpServletResponse,
	) {
		request.setAttribute(SENTENCE, texts.of(refusal))
		response.setHeader(HttpHeaders.RETRY_AFTER, RETRY_SECONDS)
		response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE)
	}

	private companion object {
		/** What the error page says instead of its usual sentence for the status. */
		const val SENTENCE = "sentence"
		const val RETRY_SECONDS = "10"
	}
}

/** The user, for the header that all pages share. */
@ControllerAdvice
class CurrentUser {
	@ModelAttribute("user")
	fun user(
		@AuthenticationPrincipal user: SignedIn?,
	): SignedIn? = user
}
