package org.kduda.greedy.app.security

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.servlet.http.HttpSessionEvent
import jakarta.servlet.http.HttpSessionListener
import org.kduda.greedy.app.GreedyProperties
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterProperties
import org.springframework.context.MessageSource
import org.springframework.core.annotation.Order
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.servlet.LocaleResolver
import java.util.concurrent.atomic.AtomicInteger

/**
 * Keeps the sessions of strangers from filling the memory: every page makes one for whoever has none, and a script can
 * ask for thousands a second. Once there are as many as may be, requests without a session are refused, whatever they
 * ask for. Who has one goes on. It stands before Spring Security, which would make the session.
 *
 * Requests at the same time may each see the last place free, so there can be a few sessions more.
 */
@Component
@Order(SecurityFilterProperties.DEFAULT_FILTER_ORDER - 1)
class SessionLimit(
	private val properties: GreedyProperties,
	private val messages: MessageSource,
	private val languages: LocaleResolver,
) : OncePerRequestFilter(),
	HttpSessionListener {
	private val sessions = AtomicInteger()

	override fun sessionCreated(event: HttpSessionEvent) {
		sessions.incrementAndGet()
	}

	override fun sessionDestroyed(event: HttpSessionEvent) {
		sessions.decrementAndGet()
	}

	override fun doFilterInternal(
		request: HttpServletRequest,
		response: HttpServletResponse,
		filterChain: FilterChain,
	) = if (sessions.get() >= properties.web.maxSessions && request.getSession(false) == null) {
		refuse(request, response)
	} else {
		filterChain.doFilter(request, response)
	}

	/** As plain text: the error page would make a session too. */
	private fun refuse(
		request: HttpServletRequest,
		response: HttpServletResponse,
	) {
		response.status = HttpServletResponse.SC_SERVICE_UNAVAILABLE
		response.setHeader(HttpHeaders.RETRY_AFTER, RETRY_SECONDS)
		response.contentType = "${MediaType.TEXT_PLAIN_VALUE};charset=UTF-8"
		response.writer.write(messages.getMessage("error.full", null, languages.resolveLocale(request)))
	}

	private companion object {
		const val RETRY_SECONDS = "600"
	}
}
