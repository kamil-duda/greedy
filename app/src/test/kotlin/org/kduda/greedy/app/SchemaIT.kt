package org.kduda.greedy.app

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import org.kduda.greedy.testing.containers.TestStack
import org.postgresql.PGConnection
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.StringReader
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

/**
 * The schema as the app's migrations leave it, and what each database role may do: the app (`greedy_app`) works on its
 * tables without DDL and without reading row values, Spark (`greedy_spark`) reads rows and writes rules, and neither
 * reaches what it has no use for.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class SchemaIT {
	@Autowired
	private lateinit var jdbc: JdbcTemplate

	@Test
	fun `the migrations ran as the schema owner, and the app works as greedy_app`() {
		superuser().use { it.single("select installed_by from flyway_schema_history where version = '1'") } shouldBe
			TestStack.postgres.username
		jdbc.queryForObject("select current_user", String::class.java) shouldBe "greedy_app"
	}

	@Test
	fun `a database error does not quote the row it is about`() {
		val insert = "insert into users (username, password_hash, role) values ('schema-secret', '-', 'USER')"
		jdbc.update(insert)

		val failure = shouldThrow<SQLException> { jdbc.dataSource!!.connection.use { c -> c.update(insert) } }

		failure.message shouldContain "users_username_key"
		failure.message shouldNotContain "schema-secret"
	}

	@Test
	fun `the app role cannot create tables, not even temporary ones`() {
		app().use { it.denied("create table x (i int)") }
		app().use { it.denied("create temp table y (i int)") }
	}

	@Test
	fun `the app role works on its tables, copies rows in and analyzes them, but cannot read row values`() {
		val owner = TestUsers.create(jdbc, "schema-app").value
		app().use { c ->
			c.single("select username from users where id = $owner") shouldContain "schema-app"
			c.update("update users set failed_logins = 1 where id = $owner") shouldBe 1
			val dataset = insertDataset(c, owner)
			c.update("update datasets set status = 'READY' where id = $dataset") shouldBe 1
			val run = insertRun(c, owner, dataset)
			c.update("update runs set status = 'SUCCEEDED' where id = $run") shouldBe 1
			c.single("select status from runs where id = $run") shouldBe "SUCCEEDED"
			copyRows(c, dataset)
			c.createStatement().use { it.execute("analyze dataset_rows") }
			c.single("select count(*) from dataset_rows where dataset_id = $dataset") shouldBe "2"
			c.denied("select vals from dataset_rows")
			c.update("delete from dataset_rows where dataset_id = $dataset") shouldBe 2
			c.update("delete from runs where id = $run") shouldBe 1
			c.update("delete from datasets where id = $dataset") shouldBe 1
			c.update("delete from users where id = $owner") shouldBe 1
		}
	}

	@Test
	fun `the Spark role reads rows and writes rules, and nothing else`() {
		val owner = TestUsers.create(jdbc, "schema-spark").value
		val (dataset, run) =
			app().use { c ->
				val dataset = insertDataset(c, owner)
				copyRows(c, dataset)
				dataset to insertRun(c, owner, dataset)
			}
		spark().use { c ->
			c.single("select vals[2] from dataset_rows where dataset_id = $dataset and row_no = 1") shouldBe "y"
			c.update(insertRule(run, owner, "y")) shouldBe 1
			c.single("select count(*) from rules where run_id = $run") shouldBe "1"
			for (table in listOf("users", "datasets", "runs", "run_statistics")) {
				c.denied("select * from $table")
			}
			c.denied("update rules set support = 2")
			c.denied("delete from rules")
			c.denied("delete from dataset_rows")
		}
	}

	@Test
	fun `the Spark role cannot read the app's large objects`() {
		val oid =
			app().use { c ->
				c.autoCommit = false
				val oid = c.single("select lo_from_bytea(0, 'original'::bytea)")
				c.commit()
				oid
			}
		spark().use { it.denied("select lo_get($oid)") }
	}

	@Test
	fun `rule values sort in code-point order, whatever the database's collation`() {
		val owner = TestUsers.create(jdbc, "schema-collation").value
		val run = app().use { c -> insertRun(c, owner, insertDataset(c, owner)) }
		spark().use { c -> listOf("a", "B", "ą", "Z").forEach { c.update(insertRule(run, owner, it)) } }
		jdbc.queryForList(
			"select decision from rules where run_id = ? order by decision",
			String::class.java,
			run,
		) shouldContainExactly
			listOf("B", "Z", "a", "ą")
	}

	@Test
	fun `a password the migrations cannot take stops the app, naming the property and not the value`() {
		// Command-line arguments: they override application.yml, where default properties would not
		val args =
			(TestStack.appProperties() + ("spring.flyway.placeholders.appPassword" to "abc'd"))
				.map { (key, value) -> "--$key=$value" }
				.toTypedArray()
		val failure =
			shouldThrow<Exception> {
				SpringApplicationBuilder(GreedyApplication::class.java)
					.web(WebApplicationType.NONE)
					.run(*args)
					.close()
			}
		val messages = generateSequence<Throwable>(failure) { it.cause }.joinToString(" / ") { it.message.orEmpty() }
		messages shouldContain "spring.flyway.placeholders.appPassword"
		messages shouldNotContain "abc'd"
	}

	private fun insertDataset(
		c: Connection,
		owner: Long,
	): Long =
		c
			.single(
				"insert into datasets (owner_id, name, size_bytes, status, columns) " +
					"values ($owner, 'data.csv', 10, 'PREPARING', '{a,d}') returning id",
			).toLong()

	private fun insertRun(
		c: Connection,
		owner: Long,
		dataset: Long,
	): Long =
		c
			.single(
				"insert into runs (owner_id, dataset_id, heuristic, mode, status) " +
					"values ($owner, $dataset, 'm', 'dt', 'QUEUED') returning id",
			).toLong()

	private fun insertRule(
		run: Long,
		owner: Long,
		decision: String,
	): String =
		"insert into rules (run_id, owner_id, decision_attr, condition_attrs, condition_values, decision, support, " +
			"length) values ($run, $owner, 1, '{0}', '{x}', '$decision', 1, 1)"

	/** Two rows, `(1, y)` and `(2, n)`, through `COPY` as the app writes them. */
	private fun copyRows(
		c: Connection,
		dataset: Long,
	) {
		val csv = "$dataset,1,\"{\"\"1\"\",\"\"y\"\"}\"\n$dataset,2,\"{\"\"2\"\",\"\"n\"\"}\"\n"
		c.unwrap(PGConnection::class.java).copyAPI.copyIn(
			"copy dataset_rows (dataset_id, row_no, vals) from stdin (format csv)",
			StringReader(csv),
		) shouldBe 2L
	}

	private fun Connection.single(sql: String): String =
		createStatement().use { statement ->
			statement.executeQuery(sql).use {
				it.next() shouldBe true
				it.getString(1)
			}
		}

	private fun Connection.update(sql: String): Int = createStatement().use { it.executeUpdate(sql) }

	private fun Connection.denied(sql: String) {
		val failure = shouldThrow<SQLException> { createStatement().use { it.execute(sql) } }
		failure.message shouldContain "permission denied"
	}

	private fun app(): Connection =
		DriverManager.getConnection(TestStack.postgres.jdbcUrl, "greedy_app", TestStack.APP_PASSWORD)

	private fun spark(): Connection =
		DriverManager.getConnection(TestStack.postgres.jdbcUrl, "greedy_spark", TestStack.SPARK_PASSWORD)

	private fun superuser(): Connection = TestStack.superuser()

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}
