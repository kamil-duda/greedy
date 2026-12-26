package org.kduda.greedy.app.web

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.datasets.TusTestClient
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.runs.RunRequests
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Path

/** The app in the language of whoever uses it, wherever a sentence comes from. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class LanguagesIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var requests: RunRequests

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val user by lazy { TestUsers.withPassword(jdbc, "languages") }

	private fun page(file: DatasetId) =
		"/files/" + jdbc.queryForObject("select key::text from datasets where id = ?", String::class.java, file.value)

	@Test
	fun `the choice on the login page holds after the login, and until another one`() {
		val browser = Browser(port, "de, en;q=0.5")
		browser.get("/login").body shouldContain "<h1>Log in</h1>"

		browser.post("/settings", "language" to "pl").status shouldBe 303
		browser.get("/login").body shouldContain "<h1>Zaloguj się</h1>"
		browser.signIn(user).get("/files").body shouldContain "<h1>Twoje pliki</h1>"

		browser.post("/settings", "language" to "en")
		browser.get("/files").body shouldContain "<h1>Your files</h1>"
	}

	@Test
	fun `errors and refusals speak the language of now, not of when they happened`() {
		val refused = store.store(user.id, "refused.csv", "a\n1\n".byteInputStream())
		val polish = Browser(port, "pl").signIn(user)
		val english = Browser(port).signIn(user)

		polish.get("/files/none").body shouldContain "Pod tym adresem niczego nie ma."
		english.get("/files/none").body shouldContain "There is nothing at this address."
		polish.get(page(refused)).body shouldContain "Plik musi mieć co najmniej 2 kolumny"
		english.get(page(refused)).body shouldContain "The file needs at least 2 columns"
		TusTestClient(polish).create(TOO_MUCH, "x.csv").body() shouldContain "Twoje pliki mogą zajmować łącznie"
		TusTestClient(english).create(TOO_MUCH, "x.csv").body() shouldContain "Your files may take"
	}

	@Test
	fun `the files with rules are the same in both`() {
		val file = store.store(user.id, "same.csv", "colour,size,d\nred,1,yes\nblue,2,no\n".byteInputStream())
		val run = requests.submit(user.id, file, Mode.INFORMATION_SYSTEM, Heuristic.LOG)
		SparkStack.eventually(WAIT_SECONDS) {
			SparkStack.single("select count(*) from runs where id = ${run.id.value} and status = 'SUCCEEDED'") == 1L
		} shouldBe true
		val polish = Browser(port, "pl").signIn(user)
		val english = Browser(port).signIn(user)

		for (format in listOf("csv", "csvm", "rul", "rses")) {
			val path = "/results/${run.key}/download?format=$format"
			english.get(path).status shouldBe 200
			polish.get(path).bytes shouldBe english.get(path).bytes
		}
	}

	companion object {
		private const val WAIT_SECONDS = 90
		private const val TOO_MUCH = 3_000_000L

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			SparkStack.register(registry)
			registry.add("greedy.uploads.directory") { directory }
			registry.add("greedy.searches.at-once") { "1" }
			registry.add("greedy.limits.storage-per-user") { "2MB" }
		}
	}
}
