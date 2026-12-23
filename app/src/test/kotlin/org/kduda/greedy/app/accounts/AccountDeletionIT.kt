package org.kduda.greedy.app.accounts

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.GreedyApplication
import org.kduda.greedy.app.TestUser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.datasets.HandOverGate
import org.kduda.greedy.app.datasets.TusTestClient
import org.kduda.greedy.app.runs.RunProgress
import org.kduda.greedy.app.runs.RunRequests
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.testing.containers.TestStack
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.nio.file.Path

/** A user deleted by an admin, with everything of theirs and nothing of others'. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(HandOverGate::class)
@DirtiesContext
class AccountDeletionIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var requests: RunRequests

	@Autowired
	private lateinit var progress: RunProgress

	@Autowired
	private lateinit var gate: HandOverGate

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val admin by lazy { TestUsers.withPassword(jdbc, "deleting", Role.ADMIN) }
	private val adminBrowser by lazy { Browser(port).signIn(admin) }
	private val ewa by lazy { TestUsers.withPassword(jdbc, "leaving") }

	/** This app has started what other tests left in the queue. */
	@BeforeEach
	fun waitForOthers() {
		jdbc.update("update runs set status = 'CANCELLED' where status = 'QUEUED'")
		SparkStack.eventually(WAIT_SECONDS) { progress.running().isEmpty() } shouldBe true
	}

	@AfterEach
	fun release() = gate.release()

	private fun delete(
		user: TestUser,
		confirmation: String = user.username,
	): String {
		adminBrowser.get("/admin/users")
		adminBrowser.post("/admin/users/${user.id.value}/delete", "confirmation" to confirmation).status shouldBe 303
		return adminBrowser.get("/admin/users").body
	}

	private fun exists(user: TestUser) = single("select count(*) from users where id = ${user.id.value}") == 1L

	private fun single(sql: String) = SparkStack.single(sql)

	private fun input(name: String) = Files.newInputStream(GoldenCorpus.fromSystemProperties().input(name))

	@Test
	fun `a busy user is gone soon, with everything of theirs and nothing of others'`() {
		val session = Browser(port).signIn(ewa)
		val file = store.store(ewa.id, "large.csv", input("fixtures/tic-tac-toe"))
		val going = requests.submit(ewa.id, file, Mode.INFORMATION_SYSTEM, Heuristic.M).id
		SparkStack.eventually(WAIT_SECONDS) { single("select progress from runs where id = ${going.value}") > 0 } shouldBe
			true
		requests.submit(ewa.id, file, Mode.INFORMATION_SYSTEM, Heuristic.RM)
		val client = TusTestClient(session)
		val upload = client.created(1000, "arriving.csv")
		client.patch(upload, 0, "a,d\n1,y\n".toByteArray())
		val large = single("select original_oid from datasets where id = ${file.value}")
		val jan = TestUsers.withPassword(jdbc, "staying")
		val kept = store.store(jan.id, "kept.csv", CSV.byteInputStream())

		val start = System.nanoTime()
		delete(ewa)

		client.patch(upload, 8, "2,n\n".toByteArray()) shouldBe TusTestClient.UNAUTHORIZED
		session.get("/").location shouldBe "/login"
		SparkStack.eventually(SOON) { !exists(ewa) } shouldBe true
		println("Deleting: a busy user was gone after ${(System.nanoTime() - start) / MILLION} ms")
		for (table in listOf("datasets", "runs", "rules", "run_statistics")) {
			withClue(table) { single("select count(*) from $table where owner_id = ${ewa.id.value}") shouldBe 0 }
		}
		single("select count(*) from dataset_rows where dataset_id = ${file.value}") shouldBe 0
		single("select count(*) from pg_largeobject_metadata where oid = $large") shouldBe 0
		Files.exists(directory.resolve("uploads").resolve(upload.substringAfterLast('/'))) shouldBe false

		store.find(jan.id, kept)?.status shouldBe DatasetStatus.READY
		single("select count(*) from dataset_rows where dataset_id = ${kept.value}") shouldBe 2
		adminBrowser.post("/admin/users", "username" to ewa.username, "role" to "USER")
		adminBrowser.get("/admin/users").body shouldContain "The temporary password of ${ewa.username}"
	}

	@Test
	fun `a deletion cut short by a restart goes on, and until its end the list says so`() {
		store.store(ewa.id, "x.csv", CSV.byteInputStream())
		gate.hold()

		delete(ewa) shouldContain "Being deleted"
		exists(ewa) shouldBe true
		Browser(port).signIn(ewa.username, ewa.password).location shouldBe "/login?failed"

		val again = SpringApplicationBuilder(GreedyApplication::class.java).web(WebApplicationType.NONE)
		again.run(*settings().map { (key, value) -> "--$key=$value" }.toTypedArray()).use {
			SparkStack.eventually(SOON) { !exists(ewa) } shouldBe true
		}
	}

	@Test
	fun `a file that came late goes with the next pass`() {
		jdbc.update("update users set deleting = true where id = ?", ewa.id.value)
		store.store(ewa.id, "late.csv", CSV.byteInputStream())

		deletion.recheck()

		SparkStack.eventually(SOON) { !exists(ewa) } shouldBe true
	}

	@Autowired
	private lateinit var deletion: AccountDeletion

	@Test
	fun `a wrong name, the own account and one that does not exist are refused`() {
		delete(ewa, confirmation = "someone") shouldContain "Nothing was deleted"
		delete(admin) shouldContain "your own account"
		adminBrowser.post("/admin/users/${Long.MAX_VALUE}/delete", "confirmation" to "x").status shouldBe 404

		Browser(port).signIn(ewa.username, ewa.password).location shouldBe "/"
	}

	companion object {
		private const val CSV = "a,d\n1,y\n2,n\n"
		private const val WAIT_SECONDS = 90
		private const val SOON = 30
		private const val MILLION = 1_000_000L

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		private fun settings() = TestStack.appProperties() + mapOf("greedy.uploads.directory" to "$directory")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			SparkStack.register(registry)
			registry.add("greedy.uploads.directory") { directory }
			registry.add("greedy.searches.at-once") { "1" }
		}
	}
}
