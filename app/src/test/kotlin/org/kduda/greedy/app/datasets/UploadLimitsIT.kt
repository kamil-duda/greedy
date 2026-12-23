package org.kduda.greedy.app.datasets

import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors

/** What a user may keep, over HTTP: here 3 files of 1 MB together. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class UploadLimitsIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private fun client(user: TestUser) = TusTestClient(Browser(port).signIn(user))

	private val user by lazy { TestUsers.withPassword(jdbc, "limited") }
	private val client by lazy { client(user) }

	@Test
	fun `a file too many is refused, deleting one makes room, others are not concerned`() {
		val first = client.created(10, "1.csv")
		repeat(2) { client.created(10, "more.csv") }
		val before = uploads()

		val refused = client.create(10, "4.csv")

		refused.statusCode() shouldBe TOO_LARGE
		refused.headers().firstValue("Content-Type").get() shouldBe "text/plain;charset=UTF-8"
		refused.body() shouldContain "You have 3 files"
		uploads() shouldBe before
		client(TestUsers.withPassword(jdbc, "other")).create(10, "x.csv").statusCode() shouldBe TusTestClient.CREATED

		client.delete(first) shouldBe TusTestClient.NO_CONTENT
		client.create(10, "4.csv").statusCode() shouldBe TusTestClient.CREATED
	}

	@Test
	fun `files count with the length they announced, up to the last byte`() {
		client.created(MIB - 100, "big.csv")

		val refused = client.create(101, "x.csv")
		refused.statusCode() shouldBe TOO_LARGE
		refused.body() shouldContain "1 MB"
		client.create(100, "x.csv").statusCode() shouldBe TusTestClient.CREATED
	}

	@Test
	fun `a dataset being deleted makes room at once`() {
		repeat(3) { client.created(10, "x.csv") }
		jdbc.update("update datasets set status = 'DELETING' where owner_id = ?", user.id.value)

		client.create(MIB, "x.csv").statusCode() shouldBe TusTestClient.CREATED
	}

	@Test
	fun `of two uploads for the last place one gets it`() {
		val clients = List(2) { client(user) }
		val threads = Executors.newFixedThreadPool(2)
		try {
			repeat(2) { client.created(1, "x.csv") }
			repeat(ROUNDS) {
				val start = CyclicBarrier(2)
				val answers =
					clients
						.map {
							Callable {
								start.await()
								it.create(1, "last.csv")
							}
						}.let(threads::invokeAll)
						.map { it.get() }

				answers.map { it.statusCode() } shouldContainExactlyInAnyOrder listOf(TusTestClient.CREATED, TOO_LARGE)
				val created = answers.first { it.statusCode() == TusTestClient.CREATED }
				client.delete(created.headers().firstValue("Location").get()) shouldBe TusTestClient.NO_CONTENT
			}
		} finally {
			threads.shutdown()
		}
	}

	@Test
	fun `an upload has to say its length first`() {
		val before = uploads()

		client.createWithoutLength() shouldBe LENGTH_REQUIRED

		uploads() shouldBe before
		jdbc.queryForObject("select count(*) from datasets where owner_id = ?", Long::class.java, user.id.value) shouldBe 0
	}

	@Test
	fun `a length below zero makes no room`() {
		val before = uploads()

		client.create(-1, "x.csv").statusCode() shouldBe BAD_REQUEST
		client.create(-MIB * 1000, "x.csv").statusCode() shouldBe BAD_REQUEST

		uploads() shouldBe before
	}

	@Test
	fun `an upload takes no more bytes than it announced`() {
		val path = client.created(100, "small.csv")
		val csv = "a,d\n".repeat(100_000).toByteArray()

		client.patch(path, 0, csv) shouldBe BAD_REQUEST
		client.patchWithoutLength(path, csv) shouldBe LENGTH_REQUIRED

		client.offset(path) shouldBe 0
		Files.walk(directory).use { all ->
			all
				.filter(Files::isRegularFile)
				.mapToLong(Files::size)
				.max()
				.asLong
		} shouldBeLessThan
			csv.size.toLong()
	}

	/** The directories of the uploads on the disk. */
	private fun uploads(): Set<String> =
		if (Files.notExists(directory.resolve("uploads"))) {
			emptySet()
		} else {
			Files.list(directory.resolve("uploads")).use { all -> all.map { it.fileName.toString() }.toList().toSet() }
		}

	companion object {
		private const val MIB = 1024 * 1024L
		private const val BAD_REQUEST = 400
		private const val TOO_LARGE = 413
		private const val LENGTH_REQUIRED = 411
		private const val ROUNDS = 20

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
			registry.add("greedy.uploads.directory") { directory }
			registry.add("greedy.limits.files-per-user") { "3" }
			registry.add("greedy.limits.storage-per-user") { "1MB" }
		}
	}
}
