package org.kduda.greedy.app.web

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldNotContainIgnoringCase
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.accounts.AccountProblem
import org.kduda.greedy.app.accounts.BadName
import org.kduda.greedy.app.accounts.LastAdmin
import org.kduda.greedy.app.accounts.NameTaken
import org.kduda.greedy.app.accounts.NotConfirmed
import org.kduda.greedy.app.accounts.NotRepeated
import org.kduda.greedy.app.accounts.NotYourself
import org.kduda.greedy.app.accounts.PasswordTooLong
import org.kduda.greedy.app.accounts.PasswordTooShort
import org.kduda.greedy.app.accounts.SamePassword
import org.kduda.greedy.app.accounts.WrongPassword
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.DuplicateColumns
import org.kduda.greedy.app.datasets.EmptyFile
import org.kduda.greedy.app.datasets.HeaderOnly
import org.kduda.greedy.app.datasets.HeaderTooLong
import org.kduda.greedy.app.datasets.MalformedCsv
import org.kduda.greedy.app.datasets.NotUtf8
import org.kduda.greedy.app.datasets.NulCharacter
import org.kduda.greedy.app.datasets.RaggedRow
import org.kduda.greedy.app.datasets.TooFewColumns
import org.kduda.greedy.app.datasets.UploadProblem
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.export.FormatUnavailable
import org.kduda.greedy.app.export.LegacyFormat
import org.kduda.greedy.app.runs.RunStatus
import org.kduda.greedy.app.runs.testDataset
import org.kduda.greedy.app.runs.testRun
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.context.support.ResourceBundleMessageSource
import java.util.ResourceBundle

class TextsTest {
	private val texts = Texts(ResourceBundleMessageSource().apply { setBasename("messages") })
	private val dataset = testDataset(DatasetId(1), OwnerId(1), DatasetStatus.READY)

	private fun refused(problem: UploadProblem) = refused(problem.code, problem.args)

	private fun refused(
		code: String,
		args: List<String> = emptyList(),
	) = texts.state(dataset.copy(status = DatasetStatus.FAILED, errorCode = code, errorArgs = args))

	/** A sentence has no holes and no marks of its pattern left. */
	private fun String.isWhole() =
		withClue(this) {
			for (mark in listOf("{", "}", "''", "null")) this shouldNotContain mark
		}

	@Test
	fun `every reason to refuse a file is told in a sentence`() {
		val problems =
			listOf(
				NotUtf8(7),
				NulCharacter(8),
				MalformedCsv(9),
				RaggedRow(1234, 1, 6),
				HeaderTooLong(1_048_576),
				EmptyFile,
				HeaderOnly,
				TooFewColumns(1),
				DuplicateColumns(listOf("a", "{0}")),
			)
		problems.map { it::class } shouldContainExactlyInAnyOrder UploadProblem::class.sealedSubclasses

		problems.filterNot { it is DuplicateColumns }.forEach { refused(it).isWhole() }
		refused(RaggedRow(1234, 1, 6)) shouldBe "Row 1,234 has 1 value, but the header has 6 columns."
		refused(RaggedRow(2, 5, 1)) shouldBe "Row 2 has 5 values, but the header has 1 column."
		refused(DuplicateColumns(listOf("a", "{0}"))) shouldBe
			"Column names must be unique, but “a”, “{0}” appear more than once."
		refused(DuplicateColumns(listOf("7"))) shouldBe "Column names must be unique, but “7” appears more than once."
		for (code in listOf("internal", "upload-lost")) refused(code).isWhole()
	}

	@Test
	fun `every reason to refuse a change to an account is told in a sentence`() {
		val problems =
			listOf(
				BadName,
				NameTaken,
				NotYourself,
				LastAdmin,
				WrongPassword,
				SamePassword,
				NotRepeated,
				NotConfirmed,
				PasswordTooShort(12),
				PasswordTooLong,
			)
		problems.map { it::class } shouldContainExactlyInAnyOrder AccountProblem::class.sealedSubclasses
		problems.forEach { texts.of(it).isWhole() }
	}

	@Test
	fun `every limit, state and choice has its words`() {
		Limit.entries.forEach { texts.of(LimitReached(it, "10 GB")).isWhole() }
		(DatasetStatus.entries - DatasetStatus.FAILED).forEach { texts.state(dataset.copy(status = it)).isWhole() }
		for (choice in Mode.entries + Heuristic.entries + LegacyFormat.entries) {
			texts.name(choice).isWhole()
			texts.explanation(choice).isWhole()
		}
		texts.of(FormatUnavailable(LegacyFormat.CSV_WITH_METADATA)).isWhole()
	}

	@Test
	fun `a search tells where it is, in plain steps`() {
		val arriving = dataset.copy(status = DatasetStatus.UPLOADING)
		val refused = dataset.copy(status = DatasetStatus.FAILED, errorCode = "empty-file")
		val done = testRun(1, RunStatus.SUCCEEDED)
		val everyColumn = done.copy(mode = Mode.INFORMATION_SYSTEM)

		texts.state(testRun(1, RunStatus.QUEUED), dataset, 0) shouldBe "Waiting for its turn"
		texts.state(testRun(1, RunStatus.QUEUED), arriving, 0) shouldBe "Waiting for your file"
		texts.state(testRun(1), dataset, 0) shouldBe "Reading your data"
		texts.state(testRun(1).copy(round = 1), dataset, 0) shouldBe "Finding rules"
		texts.state(done, dataset, 1) shouldBe "Done: 1 rule found"
		texts.state(done, dataset, 1234) shouldBe "Done: 1,234 rules found"
		texts.state(done, dataset, 0) shouldBe
			"Done: no rules found. The last column has only one value, or the other columns do not tell its values apart."
		texts.state(everyColumn, dataset, 0) shouldBe
			"Done: no rules found. Each column has only one value, or the other columns do not tell its values apart."
		texts.state(testRun(1, RunStatus.CANCELLED), dataset, 0) shouldBe "Stopped"
		texts.state(testRun(1, RunStatus.CANCELLED).copy(errorCode = "empty-file"), refused, 0) shouldBe "The file is empty."
		for (code in listOf("internal", "interrupted")) {
			texts.state(testRun(1, RunStatus.FAILED).copy(errorCode = code), dataset, 0).isWhole()
		}
	}

	@Test
	fun `no text says how the app works inside`() {
		val bundle = ResourceBundle.getBundle("messages")
		for (key in bundle.keys) withClue(key) { InternalWords.shouldNotBeIn(bundle.getString(key)) }
		refused(TooFewColumns(1)) shouldNotContainIgnoringCase "dataset"
	}
}
