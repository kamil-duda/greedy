package org.kduda.greedy.app.security

import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.Page
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.web.Failing
import org.kduda.greedy.app.web.Libraries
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
import java.nio.file.Path
import java.util.UUID

/** Who may use which route: a line for every route there is, and nobody reaches or changes what is another's. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthorizationMatrixIT {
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

	private val own by lazy { OwnThings(store, runs, jdbc, directory) }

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
				val things = own.of(owner, browsers.getValue(Who.OWNER))
				val before = own.state(owner)

				if (line.changes) withoutToken(line, things, browsers)
				val (refused, allowed) = line.expected.entries.partition { it.value in REFUSALS }
				for ((who, answer) in refused) {
					withClue("$who ${line.method} ${line.path(things)}") { refused(line, things, browsers.getValue(who), answer) }
				}
				withClue("the owner's things after ${line.method} ${line.path(things)}") { own.state(owner) shouldBe before }
				for ((who, answer) in allowed.sortedBy { it.key == Who.OWNER }) {
					withClue(
						"$who ${line.method} ${line.path(things)}",
					) { answer(send(line, things, browsers.getValue(who))) shouldBe answer }
				}
			}
		}
	}

	@Test
	fun `a method that a route does not have is refused and changes nothing`() {
		val owner = TestUsers.withPassword(jdbc, "methods")
		val browser = Browser(port).signIn(owner)
		val admin = signedIn("methods-admin", Role.ADMIN)
		val things = own.of(owner, browser)
		val before = own.state(owner)
		assertSoftly {
			for ((path, known) in lines.filterNot { it.route.startsWith("ANY") }.groupBy({ it.path(things) }, { it.method })) {
				// Spring Security takes the login's form, before any route
				val others = METHODS - known.toSet() - if (path == "/login") setOf("POST") else emptySet()
				val who = if (path.startsWith("/admin")) admin else browser
				for (method in others) withClue("$method $path") { who.directly(method, path).status shouldBe 405 }
				withClue("TRACE $path") { who.directly("TRACE", path).status shouldBe 405 }
				withClue("FOO $path") { who.directly("FOO", path).status shouldBe 400 }
			}
			own.state(owner) shouldBe before
		}
	}

	@Test
	fun `a token of somebody else does not count, nor one from before the login`() {
		val owner = TestUsers.withPassword(jdbc, "tokens")
		val browser = Browser(port)
		browser.get("/login")
		val early = browser.token
		browser.post("/login", "username" to owner.username, "password" to owner.password).location shouldBe "/"
		browser.get("/")
		val foreign =
			mapOf(
				"from before the login" to early,
				"of another user" to signedIn("tokens-other", Role.USER).token,
				"of a stranger" to Browser(port).apply { get("/login") }.token,
			)
		val things = own.of(owner, browser)
		val before = own.state(owner)
		assertSoftly {
			for (line in lines.filter { it.changes }) {
				for ((whose, token) in foreign) {
					withClue("${line.method} ${line.path(things)} with the token $whose") {
						answer(send(line, things, browser, token)) shouldBe "403"
					}
				}
			}
			own.state(owner) shouldBe before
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
					if (line.method == "PATCH") OwnThings.CSV else ""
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

	companion object {
		/** Controllers of the tests. */
		private val TEST_PAGES = setOf(Failing::class.java, Libraries::class.java)

		private const val FOUND = 302
		private const val HOME = "302 /"
		private const val LOGIN = "302 /login"
		private const val PASSWORD = "302 /account/password"

		/** What a browser or a script may send; a HEAD is answered like a GET. */
		private val METHODS = setOf("GET", "POST", "PUT", "PATCH", "DELETE")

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
