package org.kduda.greedy.app.golden

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.StoredRows
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.testing.containers.TestStack
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.InputTable
import org.kduda.greedy.testing.golden.InputTables
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files

/**
 * Every golden input through the upload path: its columns and rows in PostgreSQL are the ones the goldens were
 * computed from, and an input the manifest lists as rejected is refused with that code.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class GoldenUploadsIT {
	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	@Test
	fun `every golden input is stored as the goldens read it, or refused as they say`() {
		val corpus = GoldenCorpus.fromSystemProperties()
		val owner = TestUsers.create(jdbc, "golden-uploads")
		val rejections = corpus.cases().associate { it.input to it.rejected }

		for ((input, rejected) in rejections) {
			val path = corpus.input(input)
			val id = store.store(owner, "$input.csv", Files.newInputStream(path))
			val dataset = checkNotNull(store.find(owner, id))
			withClue(input) {
				if (rejected == null) {
					val expected = InputTables.read(path)
					dataset.status shouldBe DatasetStatus.READY
					dataset.columns shouldBe expected.columns
					StoredRows.of(id).map { it.second } shouldBe expected.rows
				} else {
					dataset.status shouldBe DatasetStatus.FAILED
					dataset.errorCode shouldBe rejected
				}
			}
		}
		rejections.size shouldBe 126
	}

	@Test
	fun `a golden input written as a data file of RSES is stored the same`() {
		val expected = InputTables.read(GoldenCorpus.fromSystemProperties().input("public/lenses"))
		val owner = TestUsers.create(jdbc, "golden-tab")

		val id = store.store(owner, "lenses.tab", asRsesData(expected).byteInputStream())

		val dataset = checkNotNull(store.find(owner, id))
		dataset.status shouldBe DatasetStatus.READY
		dataset.columns shouldBe expected.columns
		dataset.columnDigits shouldBe expected.columns.map { 0 }
		StoredRows.of(id).map { it.second } shouldBe expected.rows
	}

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}

/** [table], whose values are whole numbers, as a data file of RSES. */
internal fun asRsesData(table: InputTable): String =
	buildString {
		append("TABLE numbers\nATTRIBUTES ${table.columns.size}\n")
		table.columns.forEach { append(" $it numeric 0\n") }
		append("OBJECTS ${table.rows.size}\n")
		table.rows.forEach { append(" ${it.joinToString(" ")}\n") }
	}
