package org.kduda.greedy.app.web

import org.kduda.greedy.app.security.SignedIn
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping

/** The login page; Spring Security takes its form. */
@Controller
class LoginController {
	@GetMapping("/login")
	fun page(
		@AuthenticationPrincipal user: SignedIn?,
	): String = if (user == null) "login" else "redirect:/"
}
