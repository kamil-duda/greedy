package org.kduda.greedy.app.web

import org.kduda.greedy.app.GreedyProperties
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping

/** What rules are, what a file has to look like and all the rest, for people who have never heard of it. */
@Controller
class HelpController(
	private val examples: HelpExamples,
	private val choices: Choices,
	private val properties: GreedyProperties,
) {
	/** The limits as they are set, for the text. */
	class Limits(
		properties: GreedyProperties,
	) {
		val file = Readable.size(properties.uploads.maxSize.toBytes())
		val header = Readable.size(properties.uploads.headerLimit.toBytes())
		val hours = Readable.number(properties.uploads.expiration.toHours())
		val files = Readable.number(properties.limits.filesPerUser.toLong())
		val storage = Readable.size(properties.limits.storagePerUser.toBytes())
		val waiting = Readable.number(properties.limits.waitingSearchesPerUser.toLong())
	}

	@GetMapping("/help")
	fun help(model: Model): String {
		model.addAttribute("text", "help/${Language.current().code}")
		model.addAttribute("example", examples.current())
		model.addAttribute("limits", Limits(properties))
		model.addAttribute("modes", choices.modes())
		model.addAttribute("heuristics", choices.heuristics())
		model.addAttribute("formats", choices.formats())
		return "help/page"
	}
}
