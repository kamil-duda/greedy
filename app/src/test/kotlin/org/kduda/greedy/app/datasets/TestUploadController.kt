package org.kduda.greedy.app.datasets

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** The tus endpoint of the tests, which import it: the app has no upload route without a login. */
@RestController
class TestUploadController(
	private val uploads: UploadService,
) {
	@RequestMapping("\${greedy.uploads.uri:/uploads}", "\${greedy.uploads.uri:/uploads}/**")
	fun upload(
		request: HttpServletRequest,
		response: HttpServletResponse,
		@RequestHeader(OWNER) owner: Long,
	) = uploads.process(request, response, OwnerId(owner))

	companion object {
		const val OWNER = "X-Test-Owner"
	}
}
