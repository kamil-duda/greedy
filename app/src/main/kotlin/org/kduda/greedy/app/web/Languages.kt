package org.kduda.greedy.app.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.i18n.LocaleContextHolder
import org.springframework.http.HttpHeaders
import org.springframework.stereotype.Component
import org.springframework.web.servlet.LocaleResolver
import java.util.Locale

/** A language the pages speak: its sentences are in `messages.properties` or `messages_pl.properties`. */
enum class Language(
	val code: String,
	/** In the language itself, for those who do not speak the others. */
	val ownName: String,
) {
	ENGLISH("en", "English"),
	POLISH("pl", "Polski"),
	;

	val locale: Locale = Locale.forLanguageTag(code)

	companion object {
		const val COOKIE = "language"

		fun of(code: String?): Language? = entries.firstOrNull { it.code == code }

		/** Of the request that is being answered, otherwise English. */
		fun current(): Language = of(LocaleContextHolder.getLocaleContext()?.locale?.language) ?: ENGLISH
	}
}

/** The language of a request: the one chosen here, otherwise the first that the browser asks for and the app speaks. */
@Component("localeResolver")
class Languages : LocaleResolver {
	override fun resolveLocale(request: HttpServletRequest): Locale {
		val chosen = request.cookies?.firstOrNull { it.name == Language.COOKIE }?.value
		return (Language.of(chosen) ?: askedFor(request) ?: Language.ENGLISH).locale
	}

	/** Without the header the request would name this machine's own language. */
	private fun askedFor(request: HttpServletRequest): Language? =
		if (request.getHeader(HttpHeaders.ACCEPT_LANGUAGE) == null) {
			null
		} else {
			request.locales.asSequence().firstNotNullOfOrNull { Language.of(it.language) }
		}

	override fun setLocale(
		request: HttpServletRequest,
		response: HttpServletResponse?,
		locale: Locale?,
	): Unit = throw UnsupportedOperationException("SettingsController keeps the language")
}
