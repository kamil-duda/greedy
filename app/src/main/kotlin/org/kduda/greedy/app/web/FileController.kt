package org.kduda.greedy.app.web

import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.runs.RunRequests
import org.kduda.greedy.app.security.SignedIn
import org.springframework.context.NoSuchMessageException
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.util.MultiValueMap
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/** The files of the user who is signed in, and what can be done with them. */
@Controller
class FileController(
	private val datasets: DatasetRepository,
	private val requests: RunRequests,
	private val deletion: DatasetDeletion,
	private val views: Views,
	private val choices: Choices,
	private val texts: Texts,
) {
	@GetMapping(PATH)
	fun files(
		@AuthenticationPrincipal user: SignedIn,
		model: Model,
	): String {
		model.addAttribute("files", views.files(user.id))
		return "files"
	}

	@GetMapping("/files/{key}")
	fun file(
		@AuthenticationPrincipal user: SignedIn,
		@PathVariable key: String,
		@RequestParam(defaultValue = "") columns: String,
		model: Model,
	): String {
		model.addAttribute("file", views.file(find(user.id, key), allColumns = columns == ALL))
		model.addAttribute("shown", columns.takeIf { it == ALL })
		model.addAttribute("modes", choices.modes())
		model.addAttribute("heuristics", choices.heuristics())
		return "file"
	}

	/** Leads to the result, or back to the file with the reason why there is none. */
	@PostMapping("/files/{key}/results")
	@ResponseStatus(HttpStatus.SEE_OTHER)
	fun search(
		@AuthenticationPrincipal user: SignedIn,
		@PathVariable key: String,
		@RequestParam mode: String,
		@RequestParam heuristic: String,
		next: RedirectAttributes,
	): String {
		val file = find(user.id, key)
		return try {
			val run = requests.submit(user.id, file.id, choices.mode(mode), choices.heuristic(heuristic))
			"redirect:/results/${run.key}"
		} catch (e: LimitReached) {
			next.addFlashAttribute("problem", texts.of(e))
			"redirect:/files/${file.key}"
		} catch (_: NotReady) {
			// refused since the page was opened, which now says why
			"redirect:/files/${file.key}"
		}
	}

	@PostMapping("/files/{key}/delete")
	@ResponseStatus(HttpStatus.SEE_OTHER)
	fun delete(
		@AuthenticationPrincipal user: SignedIn,
		@PathVariable key: String,
	): String {
		if (!deletion.request(user.id, find(user.id, key).id)) throw NotFound()
		return "redirect:$PATH"
	}

	/** The sentence for what is wrong with a file, for the script that has looked into it before it is sent. */
	@Suppress("SwallowedException") // an address somebody has made up
	@GetMapping("$PATH/problem")
	fun problem(
		@RequestParam code: String,
		// not a list, which Spring would split at the commas in a name
		@RequestParam all: MultiValueMap<String, String>,
		@RequestParam count: Int?,
	): ResponseEntity<String> =
		try {
			ResponseEntity.ok().contentType(SENTENCE).body(sentence(code, all["args"].orEmpty(), count))
		} catch (_: NoSuchMessageException) {
			throw NotFound()
		} catch (_: IllegalArgumentException) {
			throw NotFound()
		}

	/** [count] says how many names are repeated when [args] has only some of them. */
	private fun sentence(
		code: String,
		args: List<String>,
		count: Int?,
	) = texts.problem(code, args, count ?: args.size)

	private fun find(
		owner: OwnerId,
		key: String,
	): Dataset = datasets.find(owner, Keys.parse(key)) ?: throw NotFound()

	private companion object {
		const val PATH = "/files"

		/** Shows a file with all its columns, which may be tens of thousands. */
		const val ALL = "all"
		val SENTENCE = MediaType(MediaType.TEXT_PLAIN, Charsets.UTF_8)
	}
}
