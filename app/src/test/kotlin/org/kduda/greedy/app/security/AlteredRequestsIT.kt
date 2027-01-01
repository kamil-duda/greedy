package org.kduda.greedy.app.security

import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.nio.file.Path

/** Requests that no page of the app makes, from somebody who is signed in: each is refused or harmless, none fails. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AlteredRequestsIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val own by lazy { OwnThings(store, runs, jdbc, directory) }
	private lateinit var owner: TestUser
	private lateinit var browser: Browser
	private lateinit var file: String
	private lateinit var result: String
	private lateinit var before: String

	@BeforeEach
	fun signIn() {
		owner = TestUsers.withPassword(jdbc, "altered")
		browser = Browser(port).signIn(owner)
		val things = own.of(owner, browser)
		file = "/files/${things.file}"
		result = "/results/${things.result}"
		before = own.state(owner)
	}

	/** Every address is answered with the status it stands under, without a word about the inside, and nothing changes. */
	private fun Browser.shouldGet(
		vararg answers: Pair<Int, List<String>>,
		method: String = "GET",
	) {
		assertSoftly {
			for ((status, requests) in answers) {
				for (request in requests) {
					// a form stands behind the address, after a space
					val (path, form) = "$request ".split(' ')
					withClue("$method $request".take(CLUE)) {
						val page = directly(method, path, form)
						page.status shouldBe status
						for (inside in LoginIT.INSIDES) page.body shouldNotContain inside
					}
				}
			}
			own.state(owner) shouldBe before
		}
	}

	@Test
	fun `an address that names nothing is not found or not right`() =
		browser.shouldGet(
			404 to listOf("/files/x", "/files/1-1-1-1-1", "/results/x", "/files/%F0%9F%98%80", "/files/x/compare"),
			400 to listOf("/files/%00", "/files/..%2f..%2fetc", "/files/a;b=c", "/files//x", "/results/%00"),
		)

	@Test
	fun `a result takes only what its page links to, and any text to look for`() =
		browser.shouldGet(
			400 to
				listOf("sort=x", "sort=", "column=x", "column=$LONG_NUMBER", "after=x", "after=1,2,3", "text=%ff", "stopping=x")
					.map { "$result?$it" },
			200 to
				listOf("column=-1", "column=99999", "text=%00", "text=%25_%5C", "text=${"a".repeat(7000)}").map { "$result?$it" },
		)

	@Test
	fun `a search and a download take only the choices there are`() {
		browser.shouldGet(
			400 to
				listOf("mode=x&heuristic=m", "mode=DT&heuristic=m", "mode=dt&heuristic=", "mode=dt", "heuristic=m", "")
					.map { "$file/results $it" },
			404 to listOf("/files/x/results mode=dt&heuristic=m", "/files/x/delete", "/results/x/stop"),
			method = "POST",
		)
		browser.shouldGet(
			400 to listOf("", "?format=", "?format=CSV", "?format=csv&format=rul").map { "$result/download$it" },
		)
	}

	@Test
	fun `a reason that no file is refused for has no sentence`() =
		browser.shouldGet(
			400 to listOf("", "?code=ragged-row&count=$LONG_NUMBER").map { "/files/problem$it" },
			404 to
				listOf("code=", "code=nope", "code=duplicate-column-names&args=a&count=-1", "code=unnamed-columns&args=x")
					.map { "/files/problem?$it" },
		)

	@Test
	fun `there is no way around the pages of admins`() =
		browser.shouldGet(
			403 to listOf("/admin/users", "/admin/users/", "/admin/no-such-page"),
			400 to
				listOf("/help/..;/admin/users", "/admin;x/users", "/admin%2Fusers", "//admin/users", "/uploads/../admin/users"),
			404 to listOf("/ADMIN/users"),
		)

	@Test
	fun `an admin's form that is not complete or not right changes no account`() {
		val admin =
			Browser(port).signIn(TestUsers.withPassword(jdbc, "altered-admin", Role.ADMIN)).apply {
				get("/admin/users")
			}
		val id = owner.id.value
		admin.shouldGet(
			400 to
				listOf(
					" ",
					" username=x",
					" username=x&role=ROOT",
					"/x/password",
					"/1.5/disable",
					"/$LONG_NUMBER/enable",
					"/$id/delete",
				).map { "/admin/users$it" },
			404 to listOf("/-1/password", "/0/disable", "/-1/enable", "/0/delete confirmation=x").map { "/admin/users$it" },
			method = "POST",
		)
	}

	@Test
	fun `an upload has to say numbers that can be`() {
		fun tus(
			method: String,
			path: String,
			vararg headers: String,
		): Int {
			val request =
				browser
					.request(path)
					.headers("Tus-Resumable", "1.0.0", "X-CSRF-TOKEN", browser.token, *headers)
					.method(method, HttpRequest.BodyPublishers.ofString("a,"))
			return browser.send(request, BodyHandlers.discarding()).statusCode()
		}
		val uploads =
			jdbc.queryForList(
				"select upload_id from datasets where owner_id = ?",
				String::class.java,
				owner.id.value,
			)
		val path = "/uploads/${uploads.filterNotNull().single()}"
		assertSoftly {
			for ((length, status) in mapOf("-1" to 400, "x" to 411, LONG_NUMBER to 411)) {
				withClue("a length of $length") { tus("POST", "/uploads", "Upload-Length", length) shouldBe status }
			}
			for (offset in listOf("3", "-1", "x", LONG_NUMBER)) {
				withClue("an offset of $offset") {
					tus("PATCH", path, "Content-Type", CHUNK, "Upload-Offset", offset) shouldBe 409
				}
			}
			withClue("no offset") { tus("PATCH", path, "Content-Type", CHUNK) shouldBe 409 }
			own.state(owner) shouldBe before
		}
	}

	companion object {
		/** More digits than any number of the app can have. */
		private val LONG_NUMBER = "9".repeat(30)
		private const val CHUNK = "application/offset+octet-stream"
		private const val CLUE = 120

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
