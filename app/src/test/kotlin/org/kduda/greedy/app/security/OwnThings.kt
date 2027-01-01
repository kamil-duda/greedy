package org.kduda.greedy.app.security

import io.kotest.matchers.shouldBe
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.Page
import org.kduda.greedy.app.TestUser
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.datasets.TusTestClient
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.jdbc.core.JdbcTemplate
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path

/** What a request can ask for: the things of one owner, or things that do not exist. */
class Things(
	val account: OwnerId,
	val username: String,
	val file: String,
	val result: String,
	val upload: String,
)

/** Gives users something to lose, and tells whether they still have it. Uploads are kept in [directory]. */
class OwnThings(
	private val store: DatasetStore,
	private val runs: RunRepository,
	private val jdbc: JdbcTemplate,
	private val directory: Path,
) {
	/** A file ready to be searched, with a finished search that found one rule, and an upload that has not begun. */
	fun of(
		owner: TestUser,
		browser: Browser,
	): Things {
		val file = store.store(owner.id, "own.csv", CSV.byteInputStream())
		SparkStack.eventually(WAIT_SECONDS) { store.find(owner.id, file)?.status == DatasetStatus.READY } shouldBe true
		val run = checkNotNull(runs.create(owner.id, file, Mode.DECISION_TABLE, Heuristic.M))
		jdbc.update("update runs set status = 'SUCCEEDED' where id = ?", run.id.value)
		val found = "${run.id.value}, ${owner.id.value}, 1"
		SparkStack.execute("insert into rules values ($found, '{0}', '{1}', 'y', 1, 1)")
		SparkStack.execute("insert into run_statistics values ($found, 1, 1, 1, 1, 1, 1, 1)")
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
	fun state(owner: TestUser): String {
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
		const val CSV = "a,d\n1,y\n"
		private const val WAIT_SECONDS = 30
	}
}

/** Sends a request as no page does: any [method] to [path], with the session, its token and [form]. */
fun Browser.directly(
	method: String,
	path: String,
	form: String = "",
): Page {
	val request =
		request(path)
			.header("Accept", "text/html")
			.header("X-CSRF-TOKEN", token)
			.header("Content-Type", "application/x-www-form-urlencoded")
			.method(method, HttpRequest.BodyPublishers.ofString(form))
	return Page(send(request, HttpResponse.BodyHandlers.ofByteArray()))
}
