package org.kduda.greedy.app.golden

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.datasets.TusTestClient
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.testing.golden.GoldenCase
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.InputTables
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.nio.file.Path

/**
 * Golden cases through the whole app, as a user goes: signed in, uploaded, stored in PostgreSQL, searched by Spark from
 * the file's page, stored again and downloaded from the result's, byte for byte the golden files.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class EndToEndGoldenIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val corpus = GoldenCorpus.fromSystemProperties()
	private val user by lazy { TestUsers.withPassword(jdbc, "end-to-end") }
	private val owner by lazy { user.id }
	private val browser by lazy { Browser(port).signIn(user) }

	@Test
	fun `an uploaded file gives its golden outputs, byte for byte`() {
		val cases = corpus.cases().associateBy { it.id }
		for (id in CASES) {
			val case = checkNotNull(cases[id]) { "no golden case $id" }
			val dataset = uploaded(case.input)
			withClue(id) { dataset.status shouldBe DatasetStatus.READY }

			val result = searched(dataset, case)

			withClue(id) { browser.get(result).body shouldContain "Done: " }
			sameAsGolden(case, result)
		}
	}

	@Test
	fun `the same rows in a data file of RSES give the same rules`() {
		val case = corpus.cases().single { it.id == "public/lenses is m" }
		val tab = asRsesData(InputTables.read(corpus.input(case.input))).toByteArray()
		val dataset = uploaded("lenses.tab", tab)

		sameAsGolden(case, searched(dataset, case))
	}

	@Test
	fun `a file the goldens list as rejected is refused with that problem`() {
		val rejections = corpus.cases().mapNotNull { case -> case.rejected?.let { case.input to it } }.toMap()
		rejections.keys shouldBe setOf("edge/duplicate-names", "edge/empty-file", "edge/header-only")

		for ((input, code) in rejections) {
			val dataset = uploaded(input)
			withClue(input) {
				dataset.status shouldBe DatasetStatus.FAILED
				dataset.errorCode shouldBe code
			}
		}
	}

	/** Asks for the rules of [case] on the page of [dataset] and waits for them; returns the address of the result. */
	private fun searched(
		dataset: Dataset,
		case: GoldenCase,
	): String {
		val page = "/files/${dataset.key}"
		browser.get(page).status shouldBe 200
		val started = browser.post("$page/results", "mode" to case.mode, "heuristic" to case.heuristic)
		started.status shouldBe SEE_OTHER
		val result = checkNotNull(started.location)
		SparkStack.eventually(WAIT_SECONDS) { "/stop" !in browser.get(result).body } shouldBe true
		return result
	}

	private fun sameAsGolden(
		case: GoldenCase,
		result: String,
	) {
		for (code in case.outputs.keys) {
			withClue("${case.id} $code") {
				val download = browser.get("$result/download?format=$code")
				download.status shouldBe 200
				download.body shouldBe Files.readString(corpus.output(case, code))
			}
		}
	}

	/** The dataset of golden [input], uploaded in small chunks, once the background is done with it. */
	private fun uploaded(input: String): Dataset = uploaded("$input.csv", Files.readAllBytes(corpus.input(input)))

	private fun uploaded(
		name: String,
		bytes: ByteArray,
	): Dataset {
		val client = TusTestClient(browser)
		val path = client.created(bytes.size.toLong(), name)
		if (jdbc.status(path) == "UPLOADING") client.uploadUntilRefused(path, bytes)

		SparkStack.eventually(WAIT_SECONDS) { jdbc.status(path) in listOf("READY", "FAILED") } shouldBe true
		val id = jdbc.queryForObject("select id from datasets where upload_id = ?", Long::class.java, uploadId(path))
		return checkNotNull(store.find(owner, DatasetId(checkNotNull(id))))
	}

	/** A refused header ends the upload, so the chunks after it are not found. */
	private fun TusTestClient.uploadUntilRefused(
		path: String,
		bytes: ByteArray,
	) {
		for (start in bytes.indices step CHUNK) {
			val chunk = bytes.copyOfRange(start, minOf(start + CHUNK, bytes.size))
			if (patch(path, start.toLong(), chunk) != TusTestClient.NO_CONTENT) return
		}
	}

	private fun JdbcTemplate.status(path: String): String? =
		queryForObject("select status from datasets where upload_id = ?", String::class.java, uploadId(path))

	private fun uploadId(path: String) = path.substringAfterLast('/')

	companion object {
		private const val CHUNK = 1024
		private const val WAIT_SECONDS = 60
		private const val SEE_OTHER = 303

		/** One case per way a file can be unusual, and one of each heuristic. */
		private val CASES =
			listOf(
				"fixtures/paper-sample is m",
				"fixtures/tic-tac-toe dt maxCov",
				"public/lenses dt log",
				"edge/mcd-tie dt rm",
				"edge/empty-cells is m",
				"edge/quoted-values dt poly",
				"edge/bom-crlf is maxCov",
				"edge/dotted-names dt m",
				"edge/unicode is log",
				"random/random-007 dt rm",
			)

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			SparkStack.register(registry)
			registry.add("greedy.searches.at-once") { "1" }
			registry.add("greedy.uploads.directory") { directory }
		}
	}
}
