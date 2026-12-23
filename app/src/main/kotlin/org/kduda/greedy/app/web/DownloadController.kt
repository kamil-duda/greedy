package org.kduda.greedy.app.web

import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.export.ExportService
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.security.SignedIn
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam

/** The files a user can save: their own, and the rules found in them. */
@Controller
class DownloadController(
	private val datasets: DatasetRepository,
	private val runs: RunRepository,
	private val exports: ExportService,
	private val downloads: Downloads,
	private val choices: Choices,
) {
	@GetMapping("/files/{key}/original")
	fun original(
		@AuthenticationPrincipal user: SignedIn,
		@PathVariable key: String,
		response: HttpServletResponse,
	) {
		val file = datasets.find(user.id, Keys.parse(key)) ?: throw NotFound()
		downloads.send(user.id, response, exports.original(file))
	}

	@GetMapping("/results/{key}/download")
	fun rules(
		@AuthenticationPrincipal user: SignedIn,
		@PathVariable key: String,
		@RequestParam format: String,
		response: HttpServletResponse,
	) {
		val run = runs.find(user.id, Keys.parse(key)) ?: throw NotFound()
		downloads.send(user.id, response, exports.download(user.id, run.id, choices.format(format)))
	}
}
