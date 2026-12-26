package org.kduda.greedy.app.export

import io.kotest.assertions.withClue
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.kduda.greedy.app.Browser
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.app.golden.GoldenRules
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.testing.containers.TestStack
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.LegacyCondition
import org.kduda.greedy.testing.golden.LegacyRule
import org.kduda.greedy.testing.rses.RsesColumn
import org.kduda.greedy.testing.rses.RsesRuleSetFile
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.OutputStream
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipInputStream

/** Rule sets for RSES as a browser gets them, from rules in PostgreSQL (registry #8). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RuleSetExportIT {
	@LocalServerPort
	private var port = 0

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var exports: ExportService

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val corpus = GoldenCorpus.fromSystemProperties()
	private val user by lazy { TestUsers.withPassword(jdbc, "rule-sets") }
	private val browser by lazy { Browser(port).signIn(user) }

	private val lenses by lazy {
		stored("lenses.csv", Files.readAllBytes(corpus.input("public/lenses")))
	}

	@Test
	fun `the rules for the last column are one rule set`() {
		val rules = golden("dt")
		val run = StoredRules().use { it.run(lenses, "dt", "m", rules) }

		val page = browser.get("/results/${key(run)}/download?format=rul")

		page.header("Content-Type") shouldBe "text/plain;charset=ISO-8859-2"
		page.header("Content-Disposition") shouldBe DownloadNames.contentDisposition("lenses-dt-rules-m.rul")
		val file = RsesRuleSetFile.parse(page.body)
		file.name shouldBe "lenses, dt, m"
		file.columns shouldBe checkNotNull(lenses.columns).map { RsesColumn(it, 0) }
		file.decisions shouldBe rules.map { it.decision }.distinct().sorted()
		file.rules shouldBe rules.map(::inFile)
	}

	@Test
	fun `the rules for every column are an archive with a rule set for each`() {
		val rules = golden("is")
		val columns = checkNotNull(lenses.columns)
		val run = StoredRules().use { it.run(lenses, "is", "m", rules.shuffled()) }

		val page = browser.get("/results/${key(run)}/download?format=rul")

		page.header("Content-Type") shouldBe "application/zip"
		val files = unzipped(page.bytes)
		files.keys.toList() shouldBe columns.mapIndexed { place, name -> "${place + 1}-$name.rul" }
		for ((column, content) in columns.zip(files.values)) {
			withClue(column) {
				val file = RsesRuleSetFile.parse(content.toString(Charsets.UTF_8))
				file.columns.map { it.name } shouldBe columns - column + column
				file.rules shouldBe rules.filter { it.decisionAttribute == column }.map(::inFile)
			}
		}
	}

	@Test
	fun `Polish letters come as RSES reads them, and a column without rules has no file`() {
		val dataset = stored("choroby.csv", "gorączka,kaszel,choroba\n38.5,,grypa\n36.6,mokry,żadna\n".toByteArray())
		val rules =
			listOf(
				Rule("gorączka", listOf(Condition("choroba", "żadna")), "36.6", 1),
				Rule("choroba", listOf(Condition("kaszel", "")), "grypa", 1),
			)
		val run = StoredRules().use { it.run(dataset, "is", "log", rules) }

		val files = unzipped(browser.get("/results/${key(run)}/download?format=rul").bytes)

		files.keys.toList() shouldBe listOf("1-gorączka.rul", "3-choroba.rul")
		val latin2 = Charset.forName("ISO-8859-2")
		RsesRuleSetFile.parse(files.getValue("3-choroba.rul").toString(latin2)) shouldBe
			RsesRuleSetFile(
				"choroby, is, log, choroba",
				listOf(RsesColumn("gorączka", 1), RsesColumn("kaszel", null), RsesColumn("choroba", null)),
				listOf("grypa"),
				listOf(inFile(rules.last())),
			)
	}

	@Test
	fun `200 MB of rules pass through without being held`() {
		val dataset = stored("large.csv", "a,b,c\n1,2,3\n".toByteArray())
		val run = StoredRules().use { it.run(dataset, "is", "m", emptyList()) }
		SparkStack.execute(
			"insert into rules (run_id, owner_id, decision_attr, condition_attrs, condition_values, decision, " +
				"support, length) select ${run.value}, ${user.id.value}, i % 3, array[(i + 1) % 3], " +
				"array[(select string_agg(md5(i || '-' || j), '') from generate_series(1, 62) j)], 'd' || i, 1, 1 " +
				"from generate_series(1, 100000) i",
		)
		val watched = Watched()

		exports.download(user.id, run, RuleFormat.RSES).writeTo(watched)

		// packed, letters and digits like these take about half the room
		watched.written shouldBeGreaterThan 100L * MIB
		// the rows that are fetched at a time take up to 20 MB as they come, and as much again as texts
		watched.mostHeld - watched.heldBefore shouldBeLessThan 80L * MIB
	}

	/** Counts what is written, and looks every 10 MiB at the memory in use. */
	private class Watched : OutputStream() {
		val heldBefore = held()
		var mostHeld = heldBefore
			private set
		var written = 0L
			private set

		override fun write(byte: Int) = write(byteArrayOf(byte.toByte()), 0, 1)

		override fun write(
			bytes: ByteArray,
			offset: Int,
			length: Int,
		) {
			if ((written + length) / STEP > written / STEP) mostHeld = maxOf(mostHeld, held())
			written += length
		}

		@Suppress("ExplicitGarbageCollectionCall") // what is held, without what is only not collected yet
		private fun held(): Long {
			System.gc()
			return Runtime.getRuntime().run { totalMemory() - freeMemory() }
		}
	}

	/** The golden rules of lenses in [mode] by M. */
	private fun golden(mode: String): List<Rule> =
		GoldenRules.of(
			corpus,
			corpus.cases().single {
				it.id ==
					"public/lenses $mode m"
			},
		)

	private fun inFile(rule: Rule) =
		LegacyRule(
			rule.conditions.map { LegacyCondition(it.attribute, it.value) },
			rule.decisionAttribute,
			rule.decision,
			rule.support,
		)

	private fun stored(
		name: String,
		bytes: ByteArray,
	): Dataset {
		val id = store.store(user.id, name, bytes.inputStream())
		return checkNotNull(store.find(user.id, id)).also { it.status shouldBe DatasetStatus.READY }
	}

	private fun key(run: RunId) = jdbc.queryForObject("select key from runs where id = ?", Any::class.java, run.value)

	private fun unzipped(bytes: ByteArray): Map<String, ByteArray> =
		ZipInputStream(bytes.inputStream()).use { zip ->
			generateSequence { zip.nextEntry }.associate { it.name to zip.readAllBytes() }
		}

	companion object {
		private const val MIB = 1024 * 1024
		private const val STEP = 10L * MIB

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
