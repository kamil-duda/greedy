package org.kduda.greedy.app.web

import jakarta.servlet.http.HttpServletResponse
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.export.Download
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.IOException
import java.io.OutputStream

/**
 * Sends downloads, a few at a time: each holds a database connection for as long as its client takes to read it, and
 * the rest of the app needs some too.
 */
@Component
class Downloads(
	properties: GreedyProperties,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val limits = properties.downloads

	/** How many each user has going; only those who have any. */
	private val going = HashMap<OwnerId, Int>()

	/**
	 * Writes [download] into [response]. A failure half-way is thrown, and the server then breaks the connection off, so
	 * that the browser does not keep a cut-off file as complete. A client that goes away is no failure.
	 *
	 * @throws LimitReached when too many are going already; nothing is written then
	 */
	fun send(
		owner: OwnerId,
		response: HttpServletResponse,
		download: Download,
	) {
		take(owner)
		try {
			response.contentType = download.contentType
			response.setHeader("Content-Disposition", download.contentDisposition)
			write(response, download)
		} finally {
			release(owner)
		}
	}

	@Suppress("TooGenericExceptionCaught") // whatever stops the source, the client must not take it for the end
	private fun write(
		response: HttpServletResponse,
		download: Download,
	) {
		val out = ClientStream(response.outputStream)
		try {
			download.writeTo(out)
			out.flush()
		} catch (e: Exception) {
			if (out.isGone) {
				log.debug("A client went away during a download", e)
			} else {
				// an error page, if there is still time for one, is no attachment
				if (!response.isCommitted) response.reset()
				throw e
			}
		}
	}

	@Synchronized
	private fun take(owner: OwnerId) {
		val own = going[owner] ?: 0
		if (own >= limits.perUser || going.values.sum() >= limits.atOnce) {
			throw LimitReached(Limit.DOWNLOADS, "${limits.perUser}")
		}
		going[owner] = own + 1
	}

	@Synchronized
	private fun release(owner: OwnerId) {
		going.computeIfPresent(owner) { _, own -> (own - 1).takeIf { it > 0 } }
	}

	/** Knows whether it was the client that failed. */
	private class ClientStream(
		private val out: OutputStream,
	) : OutputStream() {
		var isGone = false
			private set

		override fun write(byte: Int) = toClient { out.write(byte) }

		override fun write(
			bytes: ByteArray,
			offset: Int,
			length: Int,
		) = toClient { out.write(bytes, offset, length) }

		override fun flush() = toClient { out.flush() }

		private inline fun toClient(action: () -> Unit) =
			try {
				action()
			} catch (e: IOException) {
				isGone = true
				throw e
			}
	}
}
