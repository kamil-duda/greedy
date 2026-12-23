package org.kduda.greedy.app.web

import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.NotReady
import org.kduda.greedy.app.export.FormatUnavailable
import org.kduda.greedy.app.export.LegacyFormat
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** A controller that fails in every way there is. */
@RestController
class Failing {
	@GetMapping("/failing/{how}")
	fun fail(
		@PathVariable how: String,
		@RequestParam(required = false) number: Int?,
	): String =
		when (how) {
			"not-found" -> throw NotFound()
			"not-ready" -> throw NotReady()
			"no-statistics" -> throw FormatUnavailable(LegacyFormat.CSV_WITH_METADATA)
			"busy" -> throw LimitReached(Limit.DOWNLOADS, "2")
			"badly" -> error("secret detail $number")
			else -> how
		}
}
