package org.kduda.greedy.app.web

import org.kduda.greedy.app.accounts.Account
import org.kduda.greedy.app.accounts.AccountDeletion
import org.kduda.greedy.app.accounts.AccountRefused
import org.kduda.greedy.app.accounts.Accounts
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.accounts.TemporaryPassword
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.security.SignedIn
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDate
import java.time.ZoneId

/** An account in the list. Not what its user has uploaded: admins manage accounts, not data. */
class AccountLine(
	account: Account,
	admin: SignedIn,
) {
	val id: Long = account.id.value
	val username: String = account.username
	val role: Role = account.role
	val created: LocalDate = account.createdAt.atZone(ZoneId.systemDefault()).toLocalDate()

	/** The end of the text's key. */
	val state: String =
		when {
			account.deleting -> "deleting"
			account.disabled -> "disabled"
			account.mustChangePassword -> "temporary"
			else -> "active"
		}
	val isDisabled: Boolean = account.disabled

	/** Admins cannot lock themselves out, and an account on its way out stays as it is. */
	val isChangeable: Boolean = account.id != admin.id && !account.deleting
}

/** Admins manage accounts. Every change leads back to the list, which tells once how it went. */
@Controller
@RequestMapping(UserController.PATH)
class UserController(
	private val accounts: Accounts,
	private val deletion: AccountDeletion,
	private val texts: Texts,
) {
	@GetMapping
	fun page(
		@AuthenticationPrincipal admin: SignedIn,
		model: Model,
	): String {
		model.addAttribute("accounts", accounts.all().map { AccountLine(it, admin) })
		model.addAttribute("roles", Role.entries.reversed())
		return "users"
	}

	@PostMapping
	@ResponseStatus(HttpStatus.SEE_OTHER)
	fun create(
		@AuthenticationPrincipal admin: SignedIn,
		@RequestParam username: String,
		@RequestParam role: Role,
		next: RedirectAttributes,
	): String = change(next) { password(next, accounts.create(admin.id, username, role)) }

	@PostMapping("/{id}/password")
	@ResponseStatus(HttpStatus.SEE_OTHER)
	fun resetPassword(
		@AuthenticationPrincipal admin: SignedIn,
		@PathVariable id: Long,
		next: RedirectAttributes,
	): String = change(next) { password(next, accounts.resetPassword(admin.id, OwnerId(id))) }

	@PostMapping("/{id}/disable")
	@ResponseStatus(HttpStatus.SEE_OTHER)
	fun disable(
		@AuthenticationPrincipal admin: SignedIn,
		@PathVariable id: Long,
		next: RedirectAttributes,
	): String = change(next) { accounts.disable(admin.id, OwnerId(id)) }

	@PostMapping("/{id}/enable")
	@ResponseStatus(HttpStatus.SEE_OTHER)
	fun enable(
		@AuthenticationPrincipal admin: SignedIn,
		@PathVariable id: Long,
		next: RedirectAttributes,
	): String = change(next) { accounts.enable(admin.id, OwnerId(id)) }

	@PostMapping("/{id}/delete")
	@ResponseStatus(HttpStatus.SEE_OTHER)
	fun delete(
		@AuthenticationPrincipal admin: SignedIn,
		@PathVariable id: Long,
		@RequestParam confirmation: String,
		next: RedirectAttributes,
	): String = change(next) { deletion.request(admin.id, OwnerId(id), confirmation) }

	private fun change(
		next: RedirectAttributes,
		action: () -> Unit,
	): String {
		try {
			action()
		} catch (e: AccountRefused) {
			next.addFlashAttribute("problem", texts.of(e.problem))
		}
		return "redirect:$PATH"
	}

	private fun password(
		next: RedirectAttributes,
		made: TemporaryPassword,
	) {
		next.addFlashAttribute("made", made)
	}

	companion object {
		const val PATH = "/admin/users"
	}
}
