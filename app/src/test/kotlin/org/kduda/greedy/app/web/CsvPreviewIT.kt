package org.kduda.greedy.app.web

import com.microsoft.playwright.Page
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.BrowserStack
import org.kduda.greedy.app.datasets.UploadReader
import org.kduda.greedy.app.datasets.UploadRejected
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.File
import java.nio.file.Path
import java.util.Base64

/** The script that looks into a file before it is sent sees what the server will see. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class CsvPreviewIT {
	@LocalServerPort
	private var port = 0

	private fun <T> open(look: (Page) -> T): T =
		BrowserStack.page(port) { page ->
			page.navigate("/login")
			page.addScriptTag(Page.AddScriptTagOptions().setUrl("/assets/csv.js"))
			look(page)
		}

	/** What the script says: the columns and first rows, or the problem with its arguments. */
	private fun Page.preview(bytes: ByteArray): Pair<Any?, Any?> {
		val seen = evaluate(PREVIEW, Base64.getEncoder().encodeToString(bytes)) as Map<*, *>
		return if ("problem" in seen) seen["problem"] to seen["args"] else seen["columns"] to seen["rows"]
	}

	private fun atTheServer(bytes: ByteArray): Pair<Any?, Any?> =
		try {
			UploadReader.open(bytes.inputStream(), HEADER_LIMIT).use { table ->
				val rows = table.rows().map { it.values }.toList()
				table.columns to rows.take(PREVIEWED_ROWS)
			}
		} catch (e: UploadRejected) {
			e.problem.code to e.problem.args
		}

	@Test
	fun `every file of the corpus looks the same to both`() {
		val files =
			File(System.getProperty("greedy.repo.root"), "golden/inputs").walkTopDown().filter { it.extension == "csv" }.toList()
		files.size shouldBeGreaterThan 100

		open { page ->
			assertSoftly {
				for (file in files.filter { it.length() <= HEADER_LIMIT }) {
					withClue(file.path) { page.preview(file.readBytes()) shouldBe atTheServer(file.readBytes()) }
				}
			}
		}
	}

	@Test
	fun `what the server refuses is refused here for the same reason`() {
		open { page ->
			assertSoftly {
				for (bytes in REFUSED) {
					withClue(bytes.decodeToString()) { page.preview(bytes) shouldBe atTheServer(bytes) }
				}
			}
		}
	}

	/** Which of two problems is told first depends on how far the server has read ahead. */
	@Test
	fun `a file with two problems is refused for one of them`() {
		val bytes = "a\r\nb".toByteArray() + byteArrayOf(0xB3.toByte()) + ",c\r\n1,2\r\n".toByteArray()

		atTheServer(bytes) shouldBe ("not-utf8" to listOf("2"))
		open { page -> page.preview(bytes) shouldBe ("too-few-columns" to listOf("1")) }
	}

	@Test
	fun `odd but right files are read alike`() {
		open { page ->
			assertSoftly {
				for (text in RIGHT) {
					withClue(text) { page.preview(text.toByteArray()) shouldBe atTheServer(text.toByteArray()) }
				}
			}
		}
	}

	@Test
	fun `another separator is told apart from a single column`() {
		open { page ->
			page.preview("a;b\n1;2\n".toByteArray()) shouldBe ("other-separator" to listOf(";"))
			page.preview("a\tb\n1\t2\n".toByteArray()) shouldBe ("other-separator" to listOf("Tab"))
			page.preview("d\ny\n".toByteArray()) shouldBe ("too-few-columns" to listOf("1"))
		}
	}

	@Test
	fun `of a large file only the beginning is judged`() {
		// the limit cuts a value, and a character of two bytes, in two
		val large = "a,b\n".toByteArray() + "ż,\"x\ny\"\n".repeat(HEADER_LIMIT / 8).toByteArray() + "1\n".toByteArray()

		open { page ->
			page.preview(large) shouldBe (listOf("a", "b") to List(PREVIEWED_ROWS) { listOf("ż", "x\ny") })
			page.preview(ByteArray(2 * HEADER_LIMIT) { 'a'.code.toByte() }) shouldBe (emptyList<String>() to emptyList<String>())
		}
	}

	companion object {
		private const val HEADER_LIMIT = 1024 * 1024
		private const val PREVIEWED_ROWS = 5
		private const val PREVIEW =
			"text => Csv.preview(new Blob([Uint8Array.from(atob(text), (c) => c.charCodeAt(0))]))"

		private val REFUSED =
			listOf(
				"a,b,c\n1,\"x\ny\",3\n5,6\n",
				"a,b,c\n1,2,3\n4,5,6,7\n",
				"a,b\n1,\"2\n3,4\n",
				"a,b\n1,2\n3,\"4\"x\n",
				"\"a\"b,c\n1,2\n",
				"d\ny\nn\n",
				"a,a,d\n1,2,y\n",
				"x,y,x,d,y,x\n1,2,3,4,5,6\n",
				"a,,,b\n1,2,3,4\n",
				"a,a,,\n1,2,3,4\n",
				",,,,,\n1,2,3,4,5,6\n",
				"",
				"\n\r\n\n",
				"\uFEFF",
				"a,b,d",
				"a,b,d\n\n",
				"a,b\n1,\u0000\n",
				"a,b\r1,2\r\r\n3\r",
				"a,b\n1,2\n\"",
				"a\n\"",
			).map { it.toByteArray() } +
				listOf(
					"a,b\n1,2\n3,".toByteArray() + byteArrayOf(0xC3.toByte(), 0x28),
					"a,b\n1,2\n3,".toByteArray() + byteArrayOf(0xC3.toByte()),
				)

		private val RIGHT =
			listOf(
				"a,d\r\n\r\n1,y\r\n\r\n\r\n2,n\n\n3,y",
				"a,,b\n1,2,3\n",
				"a,b\r1,2\r3,4",
				"\uFEFFa,d\r\n1,y\r\n",
				"\uFEFF\"a\",d\n1,y\n",
				"\uFEFF\uFEFFa,\uFEFFd\n\uFEFF1,y\n",
				"a,A,a.b, a\n1,2,3,4\n",
				"a,b\n\"x \"\"y\"\"\",\"\"\n,\n",
				"a,b\n1\"2,3\"\n \"q\",2\n",
				"a,b\n\uD83D\uDE00,żółw\n",
				"a,b\n1,\n2,",
			)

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
