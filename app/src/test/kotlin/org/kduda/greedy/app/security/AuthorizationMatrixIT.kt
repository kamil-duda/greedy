package org.kduda.greedy.app.security

import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.Page
import org.kduda.greedy.app.TestUser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.datasets.TusTestClient
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.app.web.Failing
import org.kduda.greedy.app.web.Libraries
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import java.net.URLEncoder
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/** Who may use which route: a line for every route there is, and nobody reaches or changes what is another's. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthorizationMatrixIT {
	/** What a line asks for: the things of one owner, or things that do not exist. */
	private class Things(
		val account: OwnerId,
		val username: String,
		val file: String,
		val result: String,
		val upload: String,
	)

	private enum class Who { NOBODY, OWNER, USER, ADMIN, TEMPORARY }

	/** The answers in the order of [Who]: a status, and where a redirect leads if that says who was refused. */
	private class Line(
		val route: String,
		val method: String,
		answers: List<String>,
		val path: (Things) -> String,
		val fields: (Things) -> Map<String, String> = { emptyMap() },
	) {
		val expected = Who.entries.zip(answers).toMap()
		val changes = method !in setOf("GET", "HEAD")
	}

	@LocalServerPort
	private var port = 0

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	private lateinit var mapping: RequestMappingHandlerMapping

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	/** Pages of what belongs to a user: for another one, an admin too, they do not exist. */
	private fun own(answer: String) = listOf(LOGIN, answer, "404", "404", PASSWORD)

	private fun admin(answer: String) = listOf(LOGIN, "403", "403", answer, PASSWORD)

	private fun signedIn(answer: String) = listOf(LOGIN, answer, answer, answer, PASSWORD)

	private fun upload(
		owner: String,
		others: String,
	) = listOf("401", owner, others, others, "403")

	private val lines =
		listOf(
			Line("GET /login", "GET", listOf("200", HOME, HOME, HOME, PASSWORD), { "/login" }),
			Line("GET /account/password", "GET", listOf(LOGIN, "200", "200", "200", "200"), { "/account/password" }),
			Line("POST /account/password", "POST", listOf(LOGIN, "422", "422", "422", "422"), { "/account/password" }) {
				mapOf("current" to "wrong", "new" to "x", "repeated" to "y")
			},
			Line(
				"POST /settings",
				"POST",
				listOf("303", "303", "303", "303", "303"),
				{ "/settings" },
			) { mapOf("theme" to "dark") },
			Line("GET /", "GET", signedIn("200"), { "/" }),
			Line("GET /files", "GET", signedIn("200"), { "/files" }),
			Line("GET /help", "GET", signedIn("200"), { "/help" }),
			Line("GET /files/problem", "GET", signedIn("200"), { "/files/problem?code=empty-file" }),
			Line("GET /files/{key}", "GET", own("200"), { "/files/${it.file}" }),
			Line("GET /files/{key}/compare", "GET", own("200"), { "/files/${it.file}/compare" }),
			Line("GET /files/{key}/original", "GET", own("200"), { "/files/${it.file}/original" }),
			Line("POST /files/{key}/results", "POST", own("303"), { "/files/${it.file}/results" }) {
				mapOf("mode" to "dt", "heuristic" to "m")
			},
			Line("POST /files/{key}/delete", "POST", own("303"), { "/files/${it.file}/delete" }),
			Line("GET /results/{key}", "GET", own("200"), { "/results/${it.result}" }),
			Line("GET /results/{key}/download", "GET", own("200"), { "/results/${it.result}/download?format=csv" }),
			Line("POST /results/{key}/stop", "POST", own("303"), { "/results/${it.result}/stop" }),
			Line("ANY /uploads", "POST", upload("201", "201"), { "/uploads" }),
			Line("ANY /uploads/**", "HEAD", upload("204", "404"), { "/uploads/${it.upload}" }),
			Line("ANY /uploads/**", "PATCH", upload("204", "404"), { "/uploads/${it.upload}" }),
			Line("ANY /uploads/**", "DELETE", upload("204", "404"), { "/uploads/${it.upload}" }),
			Line("GET /admin/users", "GET", admin("200"), { "/admin/users" }),
			Line("POST /admin/users", "POST", admin("303"), { "/admin/users" }) {
				mapOf("username" to "made-${System.nanoTime()}", "role" to "USER")
			},
			Line("POST /admin/users/{id}/password", "POST", admin("303"), { "/admin/users/${it.account.value}/password" }),
			Line("POST /admin/users/{id}/disable", "POST", admin("303"), { "/admin/users/${it.account.value}/disable" }),
			Line("POST /admin/users/{id}/enable", "POST", admin("303"), { "/admin/users/${it.account.value}/enable" }),
			Line("POST /admin/users/{id}/delete", "POST", admin("303"), { "/admin/users/${it.account.value}/delete" }) {
				mapOf("confirmation" to it.username)
			},
		)

	@Test
	fun `every route has a line, and every line a route`() {
		val routes =
			mapping.handlerMethods
				.filterValues { it.beanType.packageName.startsWith("org.kduda.greedy") && it.beanType !in TEST_PAGES }
				.keys
				.flatMap { info ->
					val methods =
						info.methodsCondition.methods
							.map { it.name }
							.ifEmpty { listOf("ANY") }
					methods.flatMap { method -> info.patternValues.map { "$method $it" } }
				}

		lines.map { it.route }.toSet() shouldContainExactlyInAnyOrder routes
	}

	@Test
	fun `everyone gets the answer of the table, and who is refused changes and learns nothing`() {
		val others =
			mapOf(
				Who.NOBODY to Browser(port).apply { get("/login") },
				Who.USER to signedIn("other", Role.USER),
				Who.ADMIN to signedIn("other-admin", Role.ADMIN),
				Who.TEMPORARY to temporary(),
			)
		assertSoftly {
			for (line in lines) {
				val owner = TestUsers.withPassword(jdbc, "owner")
				val browsers = others + (Who.OWNER to Browser(port).signIn(owner))
				val things = thingsOf(owner, browsers.getValue(Who.OWNER))
				val before = state(owner)

				if (line.changes) withoutToken(line, things, browsers)
				val (refused, allowed) = line.expected.entries.partition { it.value in REFUSALS }
				for ((who, answer) in refused) {
					withClue("$who ${line.method} ${line.path(things)}") { refused(line, things, browsers.getValue(who), answer) }
				}
				withClue("the owner's things after ${line.method} ${line.path(things)}") { state(owner) shouldBe before }
				for ((who, answer) in allowed.sortedBy { it.key == Who.OWNER }) {
					withClue(
						"$who ${line.method} ${line.path(things)}",
					) { answer(send(line, things, browsers.getValue(who))) shouldBe answer }
				}
			}
		}
	}

	private fun refused(
		line: Line,
		things: Things,
		browser: Browser,
		expected: String,
	) {
		val page = send(line, things, browser)
		answer(page) shouldBe expected
		page.text shouldBe send(line, NOTHING, browser).text
	}

	private fun withoutToken(
		line: Line,
		things: Things,
		browsers: Map<Who, Browser>,
	) {
		for (who in listOf(Who.OWNER, Who.ADMIN)) {
			withClue("$who ${line.method} ${line.path(things)} without a token") {
				answer(send(line, things, browsers.getValue(who), token = null)) shouldBe "403"
			}
		}
	}

	private fun answer(page: Page): String = if (page.status == FOUND) "$FOUND ${page.location}" else "${page.status}"

	private fun send(
		line: Line,
		things: Things,
		browser: Browser,
		token: String? = browser.token,
	): Page {
		val request = browser.request(line.path(things)).header("Accept", "text/html")
		if (token != null) request.header("X-CSRF-TOKEN", token)
		val body =
			when {
				!line.route.startsWith("ANY /uploads") -> {
					if (line.changes) request.header("Content-Type", "application/x-www-form-urlencoded")
					line.fields(things).entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, Charsets.UTF_8)}" }
				}

				else -> {
					request.header("Tus-Resumable", "1.0.0")
					if (line.method == "POST") request.header("Upload-Length", "8")
					if (line.method == "PATCH") {
						request.header("Upload-Offset", "0").header("Content-Type", "application/offset+octet-stream")
					}
					if (line.method == "PATCH") CSV else ""
				}
			}
		request.method(line.method, HttpRequest.BodyPublishers.ofString(body))
		return Page(browser.send(request, HttpResponse.BodyHandlers.ofByteArray()))
	}

	private fun signedIn(
		name: String,
		role: Role,
	) = Browser(port).signIn(TestUsers.withPassword(jdbc, name, role))

	private fun temporary() =
		Browser(port).signIn(TestUsers.withPassword(jdbc, "temporary", mustChangePassword = true)).apply {
			// the only page such a user gets has the token
			get("/account/password")
		}

	/** A file ready to be searched, with a finished search, and an upload that has not begun. */
	private fun thingsOf(
		owner: TestUser,
		browser: Browser,
	): Things {
		val file = store.store(owner.id, "own.csv", CSV.byteInputStream())
		SparkStack.eventually(WAIT_SECONDS) { store.find(owner.id, file)?.status == DatasetStatus.READY } shouldBe true
		val run = checkNotNull(runs.create(owner.id, file, Mode.DECISION_TABLE, Heuristic.M))
		jdbc.update("update runs set status = 'SUCCEEDED' where id = ?", run.id.value)
		val upload = TusTestClient(browser).created(CSV.length.toLong(), "arriving.csv")
		return Things(
			owner.id,
			owner.username,
			"${store.find(owner.id, file)!!.key}",
			"${run.key}",
			upload.substringAfterLast('/'),
		)
	}

	/** All there is of [owner] in the database and among the files on their way. */
	private fun state(owner: TestUser): String {
		val rows =
			listOf("users where id", "datasets where owner_id", "runs where owner_id").flatMap {
				jdbc.queryForList("select t::text from (select * from $it = ? order by id) t", String::class.java, owner.id.value)
			}
		val uploads =
			jdbc.queryForList(
				"select upload_id from datasets where owner_id = ? and upload_id is not null",
				String::class.java,
				owner.id.value,
			)
		val files =
			Files.walk(directory).use { paths ->
				paths
					.filter { path -> Files.isRegularFile(path) && uploads.any { "$it" in "$path" } }
					.map { "$it ${Files.size(it)}" }
					.sorted()
					.toList()
			}
		return (rows + files).joinToString("\n")
	}

	companion object {
		/** Controllers of the tests. */
		private val TEST_PAGES = setOf(Failing::class.java, Libraries::class.java)

		private const val CSV = "a,d\n1,y\n"
		private const val FOUND = 302
		private const val HOME = "302 /"
		private const val LOGIN = "302 /login"
		private const val PASSWORD = "302 /account/password"
		private const val WAIT_SECONDS = 30

		/** The answers that say no. The password page refuses a wrong password by 422, which changes nothing either. */
		private val REFUSALS = setOf(LOGIN, PASSWORD, "401", "403", "404")

		private val NOTHING =
			Things(OwnerId(Long.MAX_VALUE), "x", "${UUID.randomUUID()}", "${UUID.randomUUID()}", "${UUID.randomUUID()}")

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
