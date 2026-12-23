package org.kduda.greedy.app.export

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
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
import java.io.ByteArrayOutputStream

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
		every { rules.exist(owner, run.id) } returns true
		every { rules.stream(owner, run.id, listOf("a", "d"), any()) } answers {
			lastArg<(Sequence<Rule>) -> Unit>()(sequenceOf(Rule("d", listOf(Condition("a", "ą")), "y", 2)))
		}
	}

	@Test
	fun `each format is a download of the same run, with its own name and content type (registry 4, 18)`() {
		val csv = exports.download(owner, run.id, LegacyFormat.CSV)
		csv.fileName shouldBe "żół_w-dt-rules-m.csv"
		csv.contentType shouldBe "text/csv;charset=UTF-8"
		csv.contentDisposition shouldBe DownloadNames.contentDisposition(csv.fileName)
		content(csv) shouldBe "0,(a = ą) -> y,1\n"

		val rses = exports.download(owner, run.id, LegacyFormat.RSES)
		rses.fileName shouldBe "żół_w-dt-rules-m.rul"
		rses.contentType shouldBe "text/plain;charset=UTF-8"
		content(rses) shouldBe "(a=ą)=>(d=y[2]) 2\n"
	}

	@Test
	fun `nothing is read before the content is asked for`() {
		exports.download(owner, run.id, LegacyFormat.CSV)

		verify(exactly = 0) { rules.stream(any(), any(), any(), any()) }
	}

	@Test
	fun `a run of another owner, one without a result and one being deleted are not found`() {
		val other = OwnerId(4)
		every { runs.find(other, run.id) } returns null
		shouldThrow<NotFound> { exports.download(other, run.id, LegacyFormat.CSV) }

		for (status in RunStatus.entries - RunStatus.SUCCEEDED) {
			every { runs.find(owner, run.id) } returns run.copy(status = status)
			shouldThrow<NotFound> { exports.download(owner, run.id, LegacyFormat.CSV) }
		}

		every { runs.find(owner, run.id) } returns run
		every { datasets.find(owner, dataset.id) } returnsMany listOf(dataset.copy(status = DatasetStatus.DELETING), null)
		shouldThrow<NotFound> { exports.download(owner, run.id, LegacyFormat.CSV) }
		shouldThrow<NotFound> { exports.download(owner, run.id, LegacyFormat.CSV) }
	}

	@Test
	fun `statistics of no rules are refused before the download starts, the other formats are empty files`() {
		every { rules.exist(owner, run.id) } returns false
		every { rules.stream(owner, run.id, any(), any()) } answers {
			lastArg<(Sequence<Rule>) -> Unit>()(emptySequence())
		}

		shouldThrow<FormatUnavailable> { exports.download(owner, run.id, LegacyFormat.CSV_WITH_METADATA) }
			.format shouldBe LegacyFormat.CSV_WITH_METADATA
		content(exports.download(owner, run.id, LegacyFormat.CSV)) shouldBe ""
		content(exports.download(owner, run.id, LegacyFormat.RSES)) shouldBe ""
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
}
