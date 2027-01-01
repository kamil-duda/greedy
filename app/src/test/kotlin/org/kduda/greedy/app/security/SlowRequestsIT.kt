package org.kduda.greedy.app.security

import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.datasets.TusTestClient
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.Socket
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import kotlin.random.Random
import kotlin.time.measureTime

/** Requests that are too large, or that take their time: nobody else may have to wait for them for long. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SlowRequestsIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	/** Sends [head] and [body] as they are, and nothing after them. */
	private fun connection(
		head: String,
		body: String = "",
	) = Socket("127.0.0.1", port).apply {
		getOutputStream().write((head.replace("\n", "\r\n") + body).toByteArray())
	}

	private fun form(
		length: Int,
		body: String,
		method: String = "POST",
	) = connection(
		"$method /login HTTP/1.1\nHost: 127.0.0.1\nConnection: close\n" +
			"Content-Type: application/x-www-form-urlencoded\nContent-Length: $length\n\n",
		body,
	)

	@Test
	fun `a form larger than any the pages send is refused`() {
		val length = 65 * KIB
		form(length, "a=" + "x".repeat(length - 2)).use {
			it.getInputStream().bufferedReader().readLine() shouldContain "413"
		}
	}

	@Test
	fun `forms that never arrive hold the app up only until their time is over`() {
		val unfinished = List(THREADS) { form(length = 100, body = "a=") }
		try {
			val waited = measureTime { Browser(port).get("/login").status shouldBe 200 }
			waited.inWholeMilliseconds shouldBeLessThan 5 * TIMEOUT
		} finally {
			unfinished.forEach(Socket::close)
		}
	}

	@Test
	fun `a form that is no POST, which no page sends, is answered without being read`() {
		for (method in listOf("PUT", "PATCH", "DELETE")) {
			form(length = Int.MAX_VALUE, body = "a=", method = method).use {
				val waited = measureTime { it.getInputStream().bufferedReader().readLine() shouldContain "302" }
				waited.inWholeMilliseconds shouldBeLessThan TIMEOUT / 2
			}
		}
	}

	@Test
	fun `a request in parts, which no page sends, is a bad request and no failure`() {
		val browser = Browser(port).signIn(TestUsers.withPassword(jdbc, "parts"))
		val request =
			browser
				.request("/files/x/results")
				.header("X-CSRF-TOKEN", browser.token)
				.header("Content-Type", "multipart/form-data")
				.POST(HttpRequest.BodyPublishers.ofString("--x"))

		browser.send(request, BodyHandlers.discarding()).statusCode() shouldBe 400
	}

	@Test
	fun `a download waits for a reader who pauses`() {
		val user = TestUsers.withPassword(jdbc, "pauses")
		val original = Random(1).nextBytes(20 * MIB)
		val id = store.store(user.id, "large.csv", original.inputStream())
		val browser = Browser(port).signIn(user)

		val path = "/files/${store.find(user.id, id)!!.key}/original"
		val cookie = "Cookie: greedy-session=${browser.session}"
		// HTTP/1.0: the file comes as it is, not in chunks with their lengths between them
		connection("GET $path HTTP/1.0\nHost: 127.0.0.1\n$cookie\n\n").use {
			val answer = it.getInputStream()
			val first = answer.readNBytes(MIB)
			Thread.sleep(TIMEOUT / 2)
			val all = first + answer.readAllBytes()
			all.takeLast(original.size).toByteArray().contentEquals(original) shouldBe true
		}
	}

	@Test
	fun `an upload that stalls is cut off, and goes on from what has arrived`() {
		val browser = Browser(port).signIn(TestUsers.withPassword(jdbc, "stalls"))
		val client = TusTestClient(browser)
		val path = client.created(2L * MIB, "stalls.csv")
		val head =
			"PATCH $path HTTP/1.1\nHost: 127.0.0.1\n" +
				"Cookie: greedy-session=${browser.session}\nX-CSRF-TOKEN: ${browser.token}\n" +
				"Tus-Resumable: 1.0.0\nUpload-Offset: 0\n" +
				"Content-Type: application/offset+octet-stream\nContent-Length: ${2 * MIB}\n\n"

		connection(head, "a,b\n" + "1,2\n".repeat(MIB / 4 - 1)).use {
			val cut = measureTime { it.getInputStream().readAllBytes() }
			cut.inWholeMilliseconds shouldBeLessThan 5 * TIMEOUT
		}

		client.offset(path) shouldBe MIB.toLong()
	}

	private companion object {
		const val KIB = 1024
		const val MIB = 1024 * KIB

		/** As many requests as the server answers at the same time. */
		const val THREADS = 200

		/** Shorter than the app's own, for the test to be quick. */
		const val TIMEOUT = 2_000L

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
			registry.add("server.tomcat.connection-timeout") { "${TIMEOUT}ms" }
		}
	}
}
