package org.kduda.greedy.app.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.security.AccountFilter
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseCookie
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import java.net.URI
import java.time.Duration

/** The style of the pages. [SYSTEM] leaves it to the browser. */
enum class Theme(
	val code: String,
) {
	SYSTEM("system"),
	LIGHT("light"),
	DARK("dark"),
	;

	companion object {
		const val COOKIE = "theme"

		fun of(code: String?): Theme = entries.firstOrNull { it.code == code } ?: SYSTEM
	}
}

/**
 * How the pages look and which language they speak, for everyone and before the login too. It is kept in the browser,
 * not in the account, because it suits the device and the login page needs it as well.
 */
@Controller
class SettingsController {
	@PostMapping(AccountFilter.SETTINGS)
	@ResponseStatus(HttpStatus.SEE_OTHER)
	fun change(
		@RequestParam(required = false) theme: String?,
		@RequestParam(required = false) language: String?,
		request: HttpServletRequest,
		response: HttpServletResponse,
	): String {
		if (theme != null) keep(Theme.COOKIE, Theme.of(theme).code, request, response)
		Language.of(language)?.let { keep(Language.COOKIE, it.code, request, response) }
		return "redirect:${pageBefore(request)}"
	}

	private fun keep(
		name: String,
		value: String,
		request: HttpServletRequest,
		response: HttpServletResponse,
	) {
		val cookie =
			ResponseCookie
				.from(name, value)
				.path("/")
				.maxAge(KEPT)
				.httpOnly(true)
				.sameSite("Lax")
				.secure(request.isSecure)
				.build()
		response.addHeader(HttpHeaders.SET_COOKIE, "$cookie")
	}

	/** The page the form was on, as the browser names it, if that is one of this app; otherwise the first page. */
	private fun pageBefore(request: HttpServletRequest): String {
		val address = request.getHeader(HttpHeaders.REFERER)?.let { runCatching { URI(it) }.getOrNull() }
		val path = address?.rawPath.orEmpty()
		val here = address?.rawAuthority == request.getHeader(HttpHeaders.HOST)
		// a path that begins with two slashes would be another site's address
		if (!here || !path.startsWith("/") || path.startsWith("//")) return "/"
		return path + address.rawQuery?.let { "?$it" }.orEmpty()
	}

	private companion object {
		val KEPT: Duration = Duration.ofDays(365)
	}
}
