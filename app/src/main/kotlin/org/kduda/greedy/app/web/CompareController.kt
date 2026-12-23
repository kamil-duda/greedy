package org.kduda.greedy.app.web

import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.security.SignedIn
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable

/** What the ways to find rules have made of one file, side by side. */
@Controller
class CompareController(
	private val datasets: DatasetRepository,
	private val comparisons: Comparisons,
) {
	@GetMapping("/files/{key}/compare")
	fun compare(
		@AuthenticationPrincipal user: SignedIn,
		@PathVariable key: String,
		model: Model,
	): String {
		val file = datasets.find(user.id, Keys.parse(key)) ?: throw NotFound()
		model.addAttribute("key", file.key)
		model.addAttribute("name", file.name)
		model.addAttribute("comparisons", comparisons.of(file))
		return "compare"
	}
}
