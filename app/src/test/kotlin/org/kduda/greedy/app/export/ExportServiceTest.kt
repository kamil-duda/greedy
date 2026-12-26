package org.kduda.greedy.app.export

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldStartWith
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.LargeObjects
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.RunStatus
import org.kduda.greedy.app.runs.testDataset
import org.kduda.greedy.app.runs.testRun
import org.kduda.greedy.rules.Mode
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipInputStream

class ExportServiceTest {
	private val owner = OwnerId(3)
	private val dataset = testDataset(DatasetId(7), owner, DatasetStatus.READY).copy(name = "żół/w.csv")
	private val run = testRun(5, RunStatus.SUCCEEDED).copy(owner = owner, dataset = dataset.id)
	private val runs = mockk<RunRepository>()
	private val datasets = mockk<DatasetRepository>()
	private val rules = mockk<RuleRepository>()
	private val largeObjects = mockk<LargeObjects>()
	private val exports = ExportService(runs, datasets, rules, largeObjects)

	init {
		every { runs.find(owner, run.id) } returns run
		every { datasets.find(owner, dataset.id) } returns dataset
		every { rules.stream(owner, run.id, listOf("a", "d"), any()) } answers {
			lastArg<(Sequence<Rule>) -> Unit>()(sequenceOf(Rule("d", listOf(Condition("a", "ą")), "y", 2)))
		}
	}

	@Test
	fun `each format is a download of the same run, with its own name and content type (registry 4, 18)`() {
		val csv = exports.download(owner, run.id, RuleFormat.CSV)
		csv.fileName shouldBe "żół_w-dt-rules-m.csv"
		csv.contentType shouldBe "text/csv;charset=UTF-8"
		csv.contentDisposition shouldBe DownloadNames.contentDisposition(csv.fileName)
		content(csv) shouldBe "0,(a = ą) -> y,1\n"

		val rses = exports.download(owner, run.id, RuleFormat.RSES_RULES_ONLY)
		rses.fileName shouldBe "żół_w-dt-rules-m-rules-only.rul"
		rses.contentType shouldBe "text/plain;charset=UTF-8"
		content(rses) shouldBe "(a=ą)=>(d=y[2]) 2\n"
	}

	@Test
	fun `the rules for one column are a rule set of RSES, in the letters of the file (registry 8)`() {
		every { datasets.find(owner, dataset.id) } returns dataset.copy(columnDigits = listOf(null, 0), charset = LATIN_2)
		storedRuleSets(RuleList(1, listOf(Rule("d", listOf(Condition("a", "ą")), "7", 2))))

		val rul = exports.download(owner, run.id, RuleFormat.RSES)

		rul.fileName shouldBe "żół_w-dt-rules-m.rul"
		rul.contentType shouldBe "text/plain;charset=ISO-8859-2"
		bytes(rul).toString(LATIN_2) shouldBe
			"RULE_SET \"żół/w, dt, m\"\nATTRIBUTES 2\n a symbolic\n d numeric 0\nDECISION_VALUES 1\n7\nRULES 1\n" +
			"(a=ą)=>(d=7[2]) 2\n"
	}

	@Test
	fun `a file read in before the kinds of its columns were kept has texts, in UTF-8`() {
		storedRuleSets(RuleList(1, listOf(Rule("d", listOf(Condition("a", "ą")), "7", 2))))

		val rul = exports.download(owner, run.id, RuleFormat.RSES)

		rul.contentType shouldBe "text/plain;charset=UTF-8"
		content(rul) shouldContain " a symbolic\n d symbolic\n"
		content(rul) shouldContain "(a=ą)"
	}

	@Test
	fun `a rule set without rules has the last column to decide`() {
		storedRuleSets()

		content(exports.download(owner, run.id, RuleFormat.RSES)) shouldEndWith
			" a symbolic\n d symbolic\nDECISION_VALUES 0\nRULES 0\n"
	}

	@Test
	fun `the rules for every column are an archive with a file for each that has some`() {
		val names = listOf("a/b: \"c\"?", "") + (3..10).map { "c$it" } + "x".repeat(200)
		every { runs.find(owner, run.id) } returns run.copy(mode = Mode.INFORMATION_SYSTEM)
		every { datasets.find(owner, dataset.id) } returns dataset.copy(columns = names)
		val sets = listOf(0, 1, 10).map { RuleList(it, listOf(Rule(names[it], listOf(Condition("c3", "1")), "y", 1))) }
		every { rules.ruleSets(owner, run.id, names, any()) } answers { sets.forEach(lastArg<(RuleSet) -> Unit>()) }

		val zip = exports.download(owner, run.id, RuleFormat.RSES)

		zip.fileName shouldBe "żół_w-is-rules-m.zip"
		zip.contentType shouldBe "application/zip"
		val files = unzipped(bytes(zip))
		files.keys.toList() shouldBe listOf("01-a_b_ _c__.rul", "02.rul", "11-${"x".repeat(60)}.rul")
		files.getValue("01-a_b_ _c__.rul") shouldStartWith
			"RULE_SET 'żół/w, is, m, a/b: \"c\"?'\nATTRIBUTES 11\n \"\" symbolic\n"
	}

	@Test
	fun `an archive without rules is empty`() {
		every { runs.find(owner, run.id) } returns run.copy(mode = Mode.INFORMATION_SYSTEM)
		storedRuleSets()

		unzipped(bytes(exports.download(owner, run.id, RuleFormat.RSES))) shouldBe emptyMap()
	}

	private fun storedRuleSets(vararg sets: RuleSet) =
		every { rules.ruleSets(owner, run.id, listOf("a", "d"), any()) } answers {
			sets.forEach(lastArg<(RuleSet) -> Unit>())
		}

	private fun unzipped(bytes: ByteArray): Map<String, String> =
		ZipInputStream(bytes.inputStream()).use { zip ->
			generateSequence { zip.nextEntry }.associate { it.name to zip.readAllBytes().toString(Charsets.UTF_8) }
		}

	private fun bytes(download: Download): ByteArray = ByteArrayOutputStream().also(download.writeTo).toByteArray()

	@Test
	fun `nothing is read before the content is asked for`() {
		exports.download(owner, run.id, RuleFormat.CSV)

		verify(exactly = 0) { rules.stream(any(), any(), any(), any()) }
	}

	@Test
	fun `a run of another owner, one without a result and one being deleted are not found`() {
		val other = OwnerId(4)
		every { runs.find(other, run.id) } returns null
		shouldThrow<NotFound> { exports.download(other, run.id, RuleFormat.CSV) }

		for (status in RunStatus.entries - RunStatus.SUCCEEDED) {
			every { runs.find(owner, run.id) } returns run.copy(status = status)
			shouldThrow<NotFound> { exports.download(owner, run.id, RuleFormat.CSV) }
		}

		every { runs.find(owner, run.id) } returns run
		every { datasets.find(owner, dataset.id) } returnsMany listOf(dataset.copy(status = DatasetStatus.DELETING), null)
		shouldThrow<NotFound> { exports.download(owner, run.id, RuleFormat.CSV) }
		shouldThrow<NotFound> { exports.download(owner, run.id, RuleFormat.CSV) }
	}

	@Test
	fun `a result without rules is saved too (registry #7)`() {
		every { rules.stream(owner, run.id, any(), any()) } answers {
			lastArg<(Sequence<Rule>) -> Unit>()(emptySequence())
		}

		content(exports.download(owner, run.id, RuleFormat.CSV_WITH_METADATA)) shouldStartWith
			"index,rule,coverage,length\n"
		content(exports.download(owner, run.id, RuleFormat.CSV)) shouldBe ""
		content(exports.download(owner, run.id, RuleFormat.RSES_RULES_ONLY)) shouldBe ""
	}

	@Test
	fun `the original keeps its bytes and its name, made safe`() {
		every { datasets.original(owner, dataset.id) } returns 77
		every { largeObjects.open(77) } answers { "a,d\n1,y".byteInputStream() }

		val original = exports.original(dataset)

		original.fileName shouldBe "żół_w.csv"
		original.contentType shouldBe "application/octet-stream"
		original.contentDisposition shouldBe DownloadNames.contentDisposition("żół_w.csv")
		content(original) shouldBe "a,d\n1,y"
	}

	@Test
	fun `an original that is not stored, or goes before it is read, is not found`() {
		every { datasets.original(owner, dataset.id) } returns null
		shouldThrow<NotFound> { exports.original(dataset) }

		every { datasets.original(owner, dataset.id) } returnsMany listOf(77, null)
		val original = exports.original(dataset)
		shouldThrow<NotFound> { content(original) }
	}

	private fun content(download: Download): String =
		ByteArrayOutputStream().also(download.writeTo).toString(Charsets.UTF_8)

	private companion object {
		val LATIN_2: Charset = Charset.forName("ISO-8859-2")
	}
}
