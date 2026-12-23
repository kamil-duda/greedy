package org.kduda.greedy.app.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.accounts.AccountRefused
import org.kduda.greedy.app.accounts.Accounts
import org.kduda.greedy.app.accounts.NotRepeated
import org.kduda.greedy.app.security.AccountFilter
import org.kduda.greedy.app.security.Sessions
import org.kduda.greedy.app.security.SignedIn
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping

/** The three fields of the form. */
class PasswordChange(
	val current: String,
	val new: String,
	val repeated: String,
)

/** Users change their own password. It ends their other sessions; this one goes on. */
@Controller
class PasswordController(
	private val accounts: Accounts,
	private val sessions: Sessions,
	private val texts: Texts,
) {
	@GetMapping(AccountFilter.PASSWORD)
	fun page(): String = "password"

	@PostMapping(AccountFilter.PASSWORD)
	fun change(
		@AuthenticationPrincipal user: SignedIn,
		form: PasswordChange,
		request: HttpServletRequest,
		response: HttpServletResponse,
		model: Model,
	): String =
		try {
			if (form.new != form.repeated) throw AccountRefused(NotRepeated)
			val version = accounts.changePassword(user.id, user.credentialsVersion, form.current, form.new)
			// without one, the next request finds the session ended
			if (version != null) sessions.renew(user.copy(credentialsVersion = version), request, response)
			"redirect:/"
		} catch (e: AccountRefused) {
			response.status = HttpStatus.UNPROCESSABLE_CONTENT.value()
			model.addAttribute("problem", texts.of(e.problem))
			"password"
		}
}
