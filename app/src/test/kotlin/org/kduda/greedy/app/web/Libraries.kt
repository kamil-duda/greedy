package org.kduda.greedy.app.web

import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ResponseBody
import java.util.concurrent.atomic.AtomicInteger

/** A page that uses the libraries of the app's pages, and code in the page itself, which must not run. */
@Controller
class Libraries {
	private val count = AtomicInteger()

	@GetMapping("/libraries")
	fun page() = "libraries"

	@GetMapping("/libraries/count")
	@ResponseBody
	fun count() = "${count.incrementAndGet()}"
}
