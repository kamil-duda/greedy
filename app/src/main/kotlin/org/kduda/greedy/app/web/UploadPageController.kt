package org.kduda.greedy.app.web

import org.kduda.greedy.app.GreedyProperties
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping

/** The first page: a file, what to look for in it, and "Find rules". Its script does the rest (`upload.js`). */
@Controller
class UploadPageController(
	private val choices: Choices,
	private val examples: HelpExamples,
	private val properties: GreedyProperties,
) {
	@GetMapping("/")
	fun page(model: Model): String {
		val largest = properties.uploads.maxSize.toBytes()
		model.addAttribute("largest", largest)
		model.addAttribute("chunk", properties.uploads.chunkSize.toBytes())
		model.addAttribute("largestReadable", Readable.size(largest))
		model.addAttribute("example", examples.current().rule)
		model.addAttribute("modes", choices.modes())
		model.addAttribute("heuristics", choices.heuristics())
		return "upload"
	}
}
