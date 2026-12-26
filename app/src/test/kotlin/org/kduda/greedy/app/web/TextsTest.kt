package org.kduda.greedy.app.web

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldNotContainIgnoringCase
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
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
import org.kduda.greedy.app.datasets.NotRses
import org.kduda.greedy.app.datasets.NotUtf8
import org.kduda.greedy.app.datasets.NulCharacter
import org.kduda.greedy.app.datasets.RaggedRow
import org.kduda.greedy.app.datasets.TooFewColumns
import org.kduda.greedy.app.datasets.UnnamedColumns
import org.kduda.greedy.app.datasets.UploadProblem
import org.kduda.greedy.app.datasets.WrongRowCount
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.Limit
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.export.RuleFormat
import org.kduda.greedy.app.runs.RunStatus
import org.kduda.greedy.app.runs.testDataset
import org.kduda.greedy.app.runs.testRun
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.context.i18n.LocaleContextHolder
import java.util.Properties

class TextsTest {
	private val texts = Texts(testMessages())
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

	@AfterEach
	fun english() = LocaleContextHolder.resetLocaleContext()

	@ParameterizedTest
	@EnumSource
	fun `every reason to refuse a file is told in a sentence`(language: Language) {
		LocaleContextHolder.setLocale(language.locale)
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
				UnnamedColumns(5, listOf(2, 3, 4)),
				NotRses(3),
				WrongRowCount(5, 4),
			)
		problems.map { it::class } shouldContainExactlyInAnyOrder UploadProblem::class.sealedSubclasses

		problems.filterNot { it is DuplicateColumns }.forEach { refused(it).isWhole() }
		for (code in listOf("internal", "upload-lost")) refused(code).isWhole()
	}

	@Test
	fun `what is wrong with a file is told with the right numbers and names`() {
		refused(RaggedRow(1234, 1, 6)) shouldBe "Row 1,234 has 1 value, but the header has 6 columns."
		refused(RaggedRow(2, 5, 1)) shouldBe "Row 2 has 5 values, but the header has 1 column."
		refused(DuplicateColumns(listOf("a", "{0}"))) shouldBe
			"Column names must be unique, but “a”, “{0}” appear more than once."
		refused(DuplicateColumns(listOf(""))) shouldBe
			"Column names must be unique, but an empty name appears more than once."
		refused(DuplicateColumns(listOf("7"))) shouldBe "Column names must be unique, but “7” appears more than once."

		refused(UnnamedColumns(3, listOf(4, 5, 6))) shouldBe
			"3 columns have no name: 4, 5, 6. Name them or delete them."
		refused(NotRses(1234)) shouldBe
			"Line 1,234 is not what a data file of RSES (.tab) has there. If this is a CSV file, change the end of its name " +
			"to “.csv” and upload it again."
		refused(WrongRowCount(1, 2000)) shouldBe
			"The file says it has 1 row with data, but it has 2,000. Check that it is complete, or correct the number after " +
			"OBJECTS."

		LocaleContextHolder.setLocale(Language.POLISH.locale)
		refused(RaggedRow(1234, 1, 6)) shouldBe
			"W wierszu 1\u00A0234 liczba wartości (1) jest inna niż liczba kolumn w nagłówku (6)."
		refused(DuplicateColumns(listOf("a", "{0}"))) shouldBe
			"Nazwy kolumn nie mogą się powtarzać. Powtórzone nazwy: „a”, „{0}”."
	}

	@Test
	fun `of many columns that are wrong a few are named, and the others counted`() {
		refused(DuplicateColumns(listOf("a", "b", "c", "d", "e"))) shouldBe
			"Column names must be unique, but “a”, “b”, “c” and 2 more appear more than once."
		refused(DuplicateColumns(listOf("x".repeat(101)))) shouldBe
			"Column names must be unique, but “${"x".repeat(100)}…” appears more than once."
		refused(UnnamedColumns(1234, listOf(2, 3, 4))) shouldBe
			"1,234 columns have no name: 2, 3, 4 and 1,231 more. Name them or delete them."

		LocaleContextHolder.setLocale(Language.POLISH.locale)
		refused(DuplicateColumns(listOf("a", "b", "c", "d", "e"))) shouldBe
			"Nazwy kolumn nie mogą się powtarzać. Powtórzone nazwy: „a”, „b”, „c” i jeszcze 2."
		refused(UnnamedColumns(5, listOf(2, 3, 4))) shouldBe
			"Liczba kolumn bez nazwy: 5 (2, 3, 4 i jeszcze 2). Nazwij je albo usuń."
	}

	@ParameterizedTest
	@EnumSource
	fun `every reason to refuse a change to an account is told in a sentence`(language: Language) {
		LocaleContextHolder.setLocale(language.locale)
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

	@ParameterizedTest
	@EnumSource
	fun `every limit, state and choice has its words`(language: Language) {
		LocaleContextHolder.setLocale(language.locale)
		Limit.entries.forEach { texts.of(LimitReached(it, "10 GB")).isWhole() }
		(DatasetStatus.entries - DatasetStatus.FAILED).forEach { texts.state(dataset.copy(status = it)).isWhole() }
		for (choice in Mode.entries + Heuristic.entries + RuleFormat.entries) {
			texts.name(choice).isWhole()
			texts.explanation(choice).isWhole()
		}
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
			"Done: no rules found. The last column has no value or only one, not counting missing values, " +
			"or the other columns do not tell its values apart."
		texts.state(everyColumn, dataset, 0) shouldBe
			"Done: no rules found. Each column has no value or only one, not counting missing values, " +
			"or the other columns do not tell its values apart."
		texts.state(testRun(1, RunStatus.CANCELLED), dataset, 0) shouldBe "Stopped"
		texts.state(testRun(1, RunStatus.CANCELLED).copy(errorCode = "empty-file"), refused, 0) shouldBe "The file is empty."
		for (code in listOf("internal", "interrupted")) {
			texts.state(testRun(1, RunStatus.FAILED).copy(errorCode = code), dataset, 0).isWhole()
		}
	}

	@Test
	fun `a search tells the same in Polish`() {
		LocaleContextHolder.setLocale(Language.POLISH.locale)

		texts.state(testRun(1, RunStatus.QUEUED), dataset, 0) shouldBe "Czeka na swoją kolej"
		texts.state(testRun(1, RunStatus.SUCCEEDED), dataset, 1234) shouldBe "Gotowe. Znalezione reguły: 1\u00A0234"
	}

	@Test
	fun `no text says how the app works inside`() {
		for ((key, sentence) in english + polish) withClue(key) { InternalWords.shouldNotBeIn(sentence) }
		refused(TooFewColumns(1)) shouldNotContainIgnoringCase "dataset"
	}

	@Test
	fun `both languages say the same`() {
		polish.keys shouldContainExactlyInAnyOrder english.keys
		for ((key, sentence) in english) {
			withClue(key) {
				if (key !in SAME) polish.getValue(key) shouldNotBe sentence
				// a number that English only uses to choose between one and many may be missing in Polish
				val needed = ARGUMENT.findAll(sentence.replace(CHOICE, "")).map { it.value }.toSet()
				val used = ARGUMENT.findAll(polish.getValue(key)).map { it.value.take(2) + "}" }.toSet()
				(needed - used).shouldBeEmpty()
				(used - ARGUMENT.findAll(sentence).map { it.value.take(2) + "}" }.toSet()).shouldBeEmpty()
			}
		}
	}

	private companion object {
		val english = sentences("messages.properties")
		val polish = sentences("messages_pl.properties")

		/** Names, and patterns without words. */
		val SAME =
			Heuristic.entries.map { "heuristic.${it.code()}.name" } +
				listOf("format.csv.name", "format.rul.name", "files.line", "users.role.ADMIN")
		val CHOICE = Regex("""\{\d,choice,(?:[^{}]|\{\d})*}""")
		val ARGUMENT = Regex("""\{\d[,}]""")

		fun sentences(file: String): Map<String, String> {
			val properties = Properties()
			TextsTest::class.java
				.getResourceAsStream("/$file")!!
				.reader()
				.use(properties::load)
			return properties.entries.associate { (key, sentence) -> "$key" to "$sentence" }
		}
	}
}
