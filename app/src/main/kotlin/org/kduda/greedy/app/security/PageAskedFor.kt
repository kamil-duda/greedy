package org.kduda.greedy.app.security

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpMethod
import org.springframework.security.web.savedrequest.RequestCache
import org.springframework.security.web.savedrequest.SavedRequest
import org.springframework.security.web.savedrequest.SimpleSavedRequest

/**
 * Remembers the page a stranger asked for, to show it after the login: only pages, not what a script asked for or what
 * a browser asks for by itself, such as an icon.
 *
 * Only its address is kept, and only a short one. Spring's own class keeps the whole request with its headers: a
 * stranger could fill a session with what is sent, and there can be many sessions.
 */
class PageAskedFor : RequestCache {
	override fun saveRequest(
		request: HttpServletRequest,
		response: HttpServletResponse,
	) {
		if (!isPage(request)) return
		val address = request.requestURI + request.queryString?.let { "?$it" }.orEmpty()
		if (address.length <= LONGEST) {
			request.session.setAttribute(ADDRESS, address)
		} else {
			removeRequest(request, response)
		}
	}

	/** The page, for the one redirect after the login: it is forgotten then. */
	override fun getRequest(
		request: HttpServletRequest,
		response: HttpServletResponse,
	): SavedRequest? {
		val address = request.getSession(false)?.getAttribute(ADDRESS) as? String
		removeRequest(request, response)
		return address?.let(::SimpleSavedRequest)
	}

	/** The page is loaded anew after the login, so no request is replaced by the one from before. */
	override fun getMatchingRequest(
		request: HttpServletRequest,
		response: HttpServletResponse,
	): HttpServletRequest? = null

	override fun removeRequest(
		request: HttpServletRequest,
		response: HttpServletResponse,
	) {
		request.getSession(false)?.removeAttribute(ADDRESS)
	}

	private fun isPage(request: HttpServletRequest) =
		request.method == HttpMethod.GET.name() && !Refusals.isScript(request) &&
			PAGES.any { "${request.requestURI}/".startsWith(it) }

	private companion object {
		const val ADDRESS = "pageAskedFor"

		/** Longer than any address the pages lead to, a text to look for in rules included. */
		const val LONGEST = 2_500

		/** What the addresses of pages begin with; the first page itself is where a login leads anyway. */
		val PAGES = listOf("/files/", "/results/", "/help/", "/account/", "/admin/")
	}
}
