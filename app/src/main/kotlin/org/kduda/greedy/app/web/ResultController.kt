package org.kduda.greedy.app.web

import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.runs.Run
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.RunRequests
import org.kduda.greedy.app.security.SignedIn
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/** What the searches of the user who is signed in have found, or how far they are. */
@Controller
class ResultController(
	private val runs: RunRepository,
	private val requests: RunRequests,
	private val views: Views,
) {
	@GetMapping("/results/{key}")
	fun result(
		@AuthenticationPrincipal user: SignedIn,
		@PathVariable key: String,
		// the page asks for itself again and again, and must not forget that the search is to stop
		@RequestParam(required = false) stopping: Boolean?,
		@ModelAttribute address: RuleAddress,
		model: Model,
	): String {
		if (stopping == true) model.addAttribute("stopping", true)
		model.addAttribute("result", views.result(find(user.id, key), address))
		return "result"
	}

	@PostMapping("/results/{key}/stop")
	@ResponseStatus(HttpStatus.SEE_OTHER)
	fun stop(
		@AuthenticationPrincipal user: SignedIn,
		@PathVariable key: String,
		next: RedirectAttributes,
	): String {
		val run = find(user.id, key)
		requests.stop(user.id, run.id)
		next.addFlashAttribute("stopping", true)
		return "redirect:/results/${run.key}"
	}

	private fun find(
		owner: OwnerId,
		key: String,
	): Run = runs.find(owner, Keys.parse(key)) ?: throw NotFound()
}
