package org.kduda.greedy.app.web

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.export.Download
import org.springframework.mock.web.MockHttpServletResponse
import java.io.IOException
import java.io.OutputStream

class DownloadsTest {
	private val downloads =
		Downloads(GreedyProperties(downloads = GreedyProperties.Downloads(atOnce = 3, perUser = 2)))
	private val ewa = OwnerId(1)

	private fun download(writeTo: (OutputStream) -> Unit) =
		Download("x.csv", "text/csv;charset=UTF-8", "attachment; filename=\"x.csv\"", writeTo)

	private fun send(
		owner: OwnerId = ewa,
		response: MockHttpServletResponse = MockHttpServletResponse(),
		writeTo: (OutputStream) -> Unit = { it.write("ok".toByteArray()) },
	) = response.also { downloads.send(owner, it, download(writeTo)) }

	/** Asks for a download while [going] others are being written, one for each owner. */
	private fun <T> during(
		going: List<OwnerId>,
		ask: () -> T,
	): T {
		var result: T? = null
		if (going.isEmpty()) return ask()
		send(going.first()) { result = during(going.drop(1), ask) }
		return result!!
	}

	@Test
	fun `a download has its content and headers`() {
		val response = send()

		response.contentAsString shouldBe "ok"
		response.contentType shouldBe "text/csv;charset=UTF-8"
		response.getHeader("Content-Disposition") shouldBe "attachment; filename=\"x.csv\""
	}

	@Test
	fun `a user has two at once, everyone together three`() {
		val refusal = shouldThrow<LimitReached> { during(listOf(ewa, ewa)) { send() } }
		refusal.limit shouldBe Limit.DOWNLOADS
		refusal.maximum shouldBe "2"

		during(listOf(ewa, ewa)) { send(OwnerId(2)).contentAsString } shouldBe "ok"
		shouldThrow<LimitReached> { during(listOf(ewa, ewa, OwnerId(2))) { send(OwnerId(3)) } }
	}

	@Test
	fun `however a download ends, its place is free again`() {
		repeat(5) { shouldThrow<IllegalStateException> { send { error("the source failed") } } }
		repeat(5) { send(response = clientGone()) { it.write(ByteArray(10)) } }
		repeat(5) { send() }
	}

	@Test
	fun `a source that fails before anything was sent leaves the headers to the error page`() {
		val response = MockHttpServletResponse()

		shouldThrow<IOException> { send(response = response) { throw IOException("the source failed") } }

		response.containsHeader("Content-Disposition") shouldBe false
	}

	@Test
	fun `a source that fails half-way is not hidden`() {
		val response = MockHttpServletResponse()

		shouldThrow<IllegalStateException> {
			send(response = response) {
				it.write("part".toByteArray())
				it.flush()
				error("the source failed")
			}
		}

		response.contentAsString shouldBe "part"
	}

	/** A response whose client has closed the connection. */
	private fun clientGone() =
		object : MockHttpServletResponse() {
			override fun getOutputStream() =
				object : jakarta.servlet.ServletOutputStream() {
					override fun write(byte: Int) = throw IOException("Broken pipe")

					override fun isReady() = true

					override fun setWriteListener(listener: jakarta.servlet.WriteListener?) = Unit
				}
		}
}
