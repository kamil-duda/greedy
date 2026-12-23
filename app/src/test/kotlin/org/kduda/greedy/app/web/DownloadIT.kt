package org.kduda.greedy.app.web

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.export.Download
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.app.security.SignedIn
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.stereotype.Controller
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import java.io.IOException
import java.io.InputStream
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Downloads as a client gets them, over a real connection. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(DownloadIT.Sources::class)
class DownloadIT {
	/** Downloads that behave as [how] says, after their first megabyte. */
	@Controller
	class Sources(
		private val downloads: Downloads,
	) {
		@GetMapping("/sources/{how}")
		fun send(
			@AuthenticationPrincipal user: SignedIn,
			@PathVariable how: String,
			response: jakarta.servlet.http.HttpServletResponse,
		) = downloads.send(
			user.id,
			response,
			Download("x.csv", "text/csv", "attachment") { out ->
				out.write(ByteArray(MIB))
				out.flush()
				when (how) {
					"fails" -> error("the source failed")
					"waits" -> gate.await(WAIT_SECONDS.toLong(), TimeUnit.SECONDS)
					else -> while (true) out.write(ByteArray(MIB))
				}
			},
		)
	}

	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val user by lazy { TestUsers.withPassword(jdbc, "download") }
	private val browser by lazy { Browser(port).signIn(user) }

	private fun open(path: String): HttpResponse<InputStream> =
		browser.send(browser.request(path), BodyHandlers.ofInputStream())

	@Test
	fun `a download that fails half-way is an error for the client, not a short file`() {
		val response = open("/sources/fails")

		response.statusCode() shouldBe 200
		shouldThrow<IOException> { response.body().readAllBytes() }
	}

	@Test
	fun `the third download of a user is refused, and an aborted one makes room`() {
		val aborted = open("/sources/endless")
		val waiting = open("/sources/waits")
		aborted.body().readNBytes(MIB).size shouldBe MIB

		val refused = browser.get("/sources/waits")

		refused.status shouldBe 503
		refused.header("Retry-After") shouldBe "10"
		refused.body shouldContain "Only a few files can be saved at the same time, 2 of them yours."

		aborted.body().close()
		SparkStack.eventually(WAIT_SECONDS) { place() } shouldBe true
		gate.countDown()
		waiting.body().readAllBytes().size shouldBe MIB
	}

	/** Whether another download gets a place. */
	private fun place(): Boolean = open("/sources/fails").run { body().close().let { statusCode() == 200 } }

	@Test
	fun `the original comes back byte for byte, under its own name`() {
		val bytes =
			"a,d\n".toByteArray() + ByteArray(3 * MIB) { "xyz,\n"[Random.nextInt(4)].code.toByte() } + "\n1,2".toByteArray()
		val id = store.store(user.id, "żółw \"1\".csv", bytes.inputStream())

		val page = browser.get("/files/${key(id)}/original")

		page.status shouldBe 200
		page.bytes.contentEquals(bytes) shouldBe true
		page.header("Content-Type") shouldBe "application/octet-stream"
		page.header("Content-Disposition")!! shouldContain "filename*=UTF-8''%C5%BC%C3%B3%C5%82w%20_1_.csv"
	}

	@Test
	fun `a file that has not arrived cannot be saved`() {
		val id = store.create(user.id, "x.csv", 5, "upload-${System.nanoTime()}")

		browser.get("/files/${key(id)}").status shouldBe 200
		browser.get("/files/${key(id)}/original").status shouldBe 404
	}

	private fun key(id: DatasetId) = store.find(user.id, id)!!.key

	companion object {
		private const val MIB = 1024 * 1024
		private const val WAIT_SECONDS = 20
		private val gate = CountDownLatch(1)

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
			registry.add("greedy.uploads.directory") { directory }
		}
	}
}
