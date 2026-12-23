package org.kduda.greedy.app.datasets

import org.kduda.greedy.app.Browser
import java.net.Socket
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Base64

/** A tus 1.0 client in the session of [browser], one request at a time. */
class TusTestClient(
	private val browser: Browser,
) {
	/** Asks for an upload of [length] bytes; its path is in `Location`. */
	fun create(
		length: Long,
		name: String?,
	): HttpResponse<String> {
		val request = request("/uploads").POST(HttpRequest.BodyPublishers.noBody()).header("Upload-Length", "$length")
		if (name != null) {
			request.header("Upload-Metadata", "filename ${Base64.getEncoder().encodeToString(name.toByteArray())}")
		}
		return browser.send(request, HttpResponse.BodyHandlers.ofString())
	}

	/** Asks for an upload whose length follows later, as tus allows. */
	fun createWithoutLength(): Int =
		send(request("/uploads").POST(HttpRequest.BodyPublishers.noBody()).header("Upload-Defer-Length", "1")).statusCode()

	/** Creates an upload and returns its path. */
	fun created(
		length: Long,
		name: String?,
	): String {
		val response = create(length, name)
		check(response.statusCode() == CREATED) { "creation answered ${response.statusCode()}" }
		return URI(response.headers().firstValue("Location").get()).path
	}

	fun patch(
		path: String,
		offset: Long,
		bytes: ByteArray,
	): Int =
		send(
			request(path)
				.method("PATCH", HttpRequest.BodyPublishers.ofByteArray(bytes))
				.header("Upload-Offset", "$offset")
				.header("Content-Type", OFFSET_STREAM),
		).statusCode()

	/** A chunk that does not say its length. */
	fun patchWithoutLength(
		path: String,
		bytes: ByteArray,
	): Int =
		send(
			request(path)
				.method("PATCH", HttpRequest.BodyPublishers.ofInputStream { bytes.inputStream() })
				.header("Upload-Offset", "0")
				.header("Content-Type", OFFSET_STREAM),
		).statusCode()

	/** The whole upload in one POST that says in a header which method it means. */
	fun overridden(
		method: String,
		path: String,
		bytes: ByteArray,
	): Int =
		send(
			request(path)
				.POST(HttpRequest.BodyPublishers.ofByteArray(bytes))
				.header("X-HTTP-Method-Override", method)
				.header("Upload-Offset", "0")
				.header("Content-Type", OFFSET_STREAM),
		).statusCode()

	/** Where the upload stands, or null when it is not found. Asks again while a broken request still holds it. */
	fun offset(path: String): Long? {
		repeat(ATTEMPTS) {
			val response = send(request(path).method("HEAD", HttpRequest.BodyPublishers.noBody()))
			when (response.statusCode()) {
				NOT_FOUND -> return null
				LOCKED -> Thread.sleep(PAUSE)
				else -> return response.headers().firstValueAsLong("Upload-Offset").asLong
			}
		}
		error("$path is still locked")
	}

	/** The key of the file an upload will be, as the answer to where it stands names it. */
	fun fileOf(path: String): String? =
		send(
			request(path).method("HEAD", HttpRequest.BodyPublishers.noBody()),
		).headers().firstValue("Greedy-File").orElse(null)

	fun delete(path: String): Int = send(request(path).DELETE()).statusCode()

	/** Uploads [bytes] from [offset] to their end in chunks of [chunk]; returns the last answer. */
	fun upload(
		path: String,
		bytes: ByteArray,
		chunk: Int,
		offset: Int = 0,
	): Int {
		var answer = 0
		for (start in offset until bytes.size step chunk) {
			answer = patch(path, start.toLong(), bytes.copyOfRange(start, minOf(start + chunk, bytes.size)))
			check(answer == NO_CONTENT) { "chunk at $start answered $answer" }
		}
		return answer
	}

	/** Announces a chunk of [announced] bytes, sends [bytes], fewer, and hangs up. */
	fun breakOff(
		path: String,
		offset: Long,
		announced: Int,
		bytes: ByteArray,
	) = Socket("127.0.0.1", browser.port).use { socket ->
		val head =
			"PATCH $path HTTP/1.1\r\nHost: 127.0.0.1\r\nCookie: greedy-session=${browser.session}\r\n" +
				"$CSRF: ${browser.token}\r\n" +
				"Tus-Resumable: 1.0.0\r\nUpload-Offset: $offset\r\nContent-Type: $OFFSET_STREAM\r\n" +
				"Content-Length: $announced\r\n\r\n"
		socket.getOutputStream().apply {
			write(head.toByteArray())
			write(bytes)
			flush()
		}
	}

	private fun request(path: String) = browser.request(path).header("Tus-Resumable", "1.0.0").header(CSRF, browser.token)

	private fun send(request: HttpRequest.Builder) = browser.send(request, HttpResponse.BodyHandlers.discarding())

	companion object {
		const val CREATED = 201
		const val NO_CONTENT = 204
		const val UNAUTHORIZED = 401
		const val NOT_FOUND = 404
		private const val CSRF = "X-CSRF-TOKEN"
		private const val LOCKED = 423
		private const val ATTEMPTS = 100
		private const val PAUSE = 100L
		private const val OFFSET_STREAM = "application/offset+octet-stream"
	}
}
