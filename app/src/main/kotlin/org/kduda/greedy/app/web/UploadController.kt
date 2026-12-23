package org.kduda.greedy.app.web

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.datasets.UploadService
import org.kduda.greedy.app.security.SignedIn
import org.springframework.http.HttpMethod
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** Resumable uploads (tus 1.0) of the user who is signed in. */
@RestController
class UploadController(
	private val uploads: UploadService,
) {
	/**
	 * tus carries out the method that the override header names. In a request without a CSRF token, such as a GET, that
	 * would let another site delete uploads, so only a POST may have it.
	 */
	@RequestMapping(UploadService.PATH, "${UploadService.PATH}/**")
	fun upload(
		request: HttpServletRequest,
		response: HttpServletResponse,
		@AuthenticationPrincipal user: SignedIn,
	) {
		if (request.getHeader("X-HTTP-Method-Override") != null && request.method != HttpMethod.POST.name()) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST)
		} else {
			uploads.process(request, response, user.id)
		}
	}
}
