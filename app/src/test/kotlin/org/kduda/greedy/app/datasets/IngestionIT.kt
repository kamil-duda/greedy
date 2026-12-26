package org.kduda.greedy.app.datasets

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.StoredRows
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.InputStream
import java.io.SequenceInputStream
import java.nio.charset.Charset
import java.util.Collections

/** Uploads stored and prepared in PostgreSQL by the app's own role. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class IngestionIT {
	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val owner by lazy { TestUsers.create(jdbc, "ingestion") }

	@Test
	fun `values that mean something to COPY, arrays or SQL come back unchanged, in numbered rows`() {
		val values =
			listOf(
				"NULL",
				"\\N",
				"{a,b}",
				"say \"hi\"",
				"back\\slash",
				"a,b",
				"it's",
				"two\nlines",
				"lone\rCR",
				"  padded  ",
				"",
				"\uFFFF",
				"😀",
				"ą",
			)
		val csv = "v,d\n" + values.joinToString("") { "\"${it.replace("\"", "\"\"")}\",y\n" }

		val id = store.store(owner, "awkward.csv", csv.byteInputStream())

		StoredRows.of(id) shouldBe values.mapIndexed { i, value -> (i + 1L) to listOf(value, "y") }
		val dataset = found(id)
		dataset.status shouldBe DatasetStatus.READY
		dataset.columns shouldBe listOf("v", "d")
		dataset.rowCount shouldBe values.size.toLong()
		dataset.sizeBytes shouldBe csv.toByteArray().size.toLong()
	}

	@Test
	fun `what the values are is kept with the file, unless it was read in before that`() {
		val csv = "size,colour,count\n38.7,żółty,1\n36,?,\n,biały,2\n"

		val id = store.store(owner, "kinds.csv", csv.byteInputStream())

		found(id).columnDigits shouldBe listOf(1, null, 0)
		found(id).charset shouldBe Charset.forName("ISO-8859-2")
		jdbc.update("update datasets set column_digits = null, charset = null where id = ?", id.value)
		found(id).columnDigits shouldBe null
		found(id).charset shouldBe null
	}

	@Test
	fun `2,000 columns are kept`() {
		val names = (1..2000).map { "c$it" }
		val id = store.store(owner, "wide.csv", "${names.joinToString(",")}\n${names.joinToString(",")}\n".byteInputStream())

		found(id).columns shouldBe names
		StoredRows.of(id).single().second shouldBe names
	}

	@Test
	fun `a ragged row far into a file leaves no rows behind`() {
		val lines = lines(50_000) { if (it == 30_000) "1,2,3\n" else "$it,y\n" }

		val id = store.store(owner, "ragged.csv", SequenceInputStream("a,d\n".byteInputStream(), lines))

		val dataset = found(id)
		dataset.status shouldBe DatasetStatus.FAILED
		dataset.errorCode shouldBe "ragged-row"
		dataset.errorArgs shouldBe listOf("30001", "3", "2")
		StoredRows.of(id).shouldBeEmpty()
	}

	@Test
	fun `a file over 4 MiB is read completely, and its original comes back byte for byte (registry 16)`() {
		val csv = ("a,d\n" + "0123456789abcdef,y\n".repeat(330_000)).toByteArray()

		val id = store.store(owner, "large.csv", csv.inputStream())

		found(id).rowCount shouldBe 330_000L
		TestStack.superuser().use { connection ->
			connection.createStatement().use { statement ->
				statement
					.executeQuery("select count(*), min(row_no), max(row_no) from dataset_rows where dataset_id = ${id.value}")
					.use {
						it.next()
						listOf(it.getLong(1), it.getLong(2), it.getLong(3)) shouldBe listOf(330_000L, 1L, 330_000L)
					}
			}
		}
		store.openOriginal(owner, id)!!.use { it.readAllBytes().contentEquals(csv) } shouldBe true
	}

	@Test
	fun `a read of one dataset's range among several uses the primary key`() {
		val ids =
			(1..3).map {
				store.store(owner, "$it.csv", SequenceInputStream("a,d\n".byteInputStream(), lines(20_000) { n -> "$n,y\n" }))
			}
		val query =
			"explain select row_no, vals from (select row_no, vals from dataset_rows where dataset_id = ${ids[1].value}) as t " +
				"where row_no >= 1 and row_no < 1001"

		val plan =
			TestStack.superuser().use { connection ->
				connection.createStatement().use { statement ->
					statement.executeQuery(query).use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
				}
			}

		plan.joinToString("\n") shouldContain "dataset_rows_pkey"
	}

	@Test
	fun `another owner finds neither the dataset nor its original`() {
		val id = store.store(owner, "mine.csv", "a,d\n1,y\n".byteInputStream())
		val other = TestUsers.create(jdbc, "ingestion-other")

		store.find(other, id) shouldBe null
		store.openOriginal(other, id) shouldBe null
	}

	@Test
	fun `closing originals gives their connections back`() {
		val id = store.store(owner, "small.csv", "a,d\n1,y\n".byteInputStream())

		repeat(30) { store.openOriginal(owner, id)!!.close() }

		found(id).status shouldBe DatasetStatus.READY
	}

	private fun found(
		id: DatasetId,
		by: OwnerId = owner,
	): Dataset = checkNotNull(store.find(by, id))

	/** Lines 1 to [count], made as they are read. */
	private fun lines(
		count: Int,
		line: (Int) -> String,
	): InputStream =
		SequenceInputStream(
			Collections.enumeration(
				(1..count).chunked(1000).map { chunk -> chunk.joinToString("", transform = line).byteInputStream() },
			),
		)

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}
