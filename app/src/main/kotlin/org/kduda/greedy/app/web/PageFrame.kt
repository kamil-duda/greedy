package org.kduda.greedy.app.web

import org.kduda.greedy.app.security.SignedIn
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.CookieValue
import org.springframework.web.bind.annotation.ModelAttribute

/** What `layout.html` needs on every page. */
@ControllerAdvice
class PageFrame {
	@ModelAttribute("user")
	fun user(
		@AuthenticationPrincipal user: SignedIn?,
	): SignedIn? = user

	@ModelAttribute("theme")
	fun theme(
		@CookieValue(Theme.COOKIE, required = false) chosen: String?,
	): Theme = Theme.of(chosen)

	@ModelAttribute("themes")
	fun themes(): List<Theme> = Theme.entries

	@ModelAttribute("otherLanguages")
	fun otherLanguages(): List<Language> = Language.entries - Language.current()
}
