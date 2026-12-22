package org.kduda.greedy.app.golden

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.app.export.ExportService
import org.kduda.greedy.app.export.FormatUnavailable
import org.kduda.greedy.app.export.StoredRules
import org.kduda.greedy.testing.containers.TestStack
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.GoldenFiles
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlin.random.Random

/**
 * Every golden output downloaded from PostgreSQL: the rules of its `.rul` file are stored as Spark stores them, in no
 * particular order, and each format is written from there.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class GoldenExportIT {
	@Autowired
	private lateinit var exports: ExportService

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val corpus = GoldenCorpus.fromSystemProperties()
	private val owner by lazy { TestUsers.create(jdbc, "golden-exports") }

	@Test
	fun `every golden output is downloaded from the stored rules of its case`() {
		val cases = corpus.cases().filter { it.outputs.isNotEmpty() }
		val datasets =
			cases.map { it.input }.distinct().associateWith { input ->
				val id = store.store(owner, "$input.csv", Files.newInputStream(corpus.input(input)))
				checkNotNull(store.find(owner, id))
			}
		val random = Random(1)
		var outputs = 0
		StoredRules().use { stored ->
			for (case in cases) {
				val rules = GoldenRules.of(corpus, case).shuffled(random)
				val run = stored.run(datasets.getValue(case.input), case.mode, case.heuristic, rules)
				for ((code, fileName) in case.outputs) {
					withClue("${case.id} $code") {
						GoldenFiles.normalize(fileName, downloaded(run, code)) shouldBe
							GoldenFiles.normalize(fileName, Files.readString(corpus.output(case, code)))
					}
					outputs++
				}
				for (code in case.formatErrors.keys) {
					withClue("${case.id} $code") {
						shouldThrow<FormatUnavailable> { exports.download(owner, run, GoldenRules.format(code)) }
					}
				}
			}
		}
		outputs shouldBe 3355
	}

	private fun downloaded(
		run: RunId,
		code: String,
	): String =
		ByteArrayOutputStream()
			.also(exports.download(owner, run, GoldenRules.format(code)).writeTo)
			.toString(Charsets.UTF_8)

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}
