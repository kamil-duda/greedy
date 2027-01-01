package org.kduda.greedy.app.web

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeSortedWith
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.TabReader
import org.kduda.greedy.app.datasets.UploadProblem
import org.kduda.greedy.app.export.RuleFormat
import org.kduda.greedy.app.runs.RunStatistics
import org.kduda.greedy.app.runs.RunStatus
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.context.i18n.LocaleContextHolder
import org.springframework.core.io.ClassPathResource
import org.springframework.test.web.servlet.get
import org.springframework.web.util.HtmlUtils
import java.text.Collator
import java.util.Properties

/** The help page tells everything, in both languages, in words for people. */
class HelpTest : PageTest() {
	private fun help(language: Language): String =
		mockMvc
			.get("/help") {
				with(signedIn(ewa))
				header("Accept-Language", language.code)
			}.andReturn()
			.response.contentAsString

	private fun String.ids(): List<String> = Regex(""" id="([^"]+)"""").findAll(this).map { it.groupValues[1] }.toList()

	private fun String.sections(): List<String> =
		Regex("""<section id="([^"]+)"""").findAll(this).map { it.groupValues[1] }.toList()

	@ParameterizedTest
	@EnumSource
	fun `every choice, format and reason to refuse a file is explained`(language: Language) {
		val problems =
			Properties()
				.apply { ClassPathResource("messages.properties").inputStream.reader().use(::load) }
				.stringPropertyNames()
				.filter { it.startsWith("file.problem.") }
				.map { it.removePrefix("file.problem.") }
				// a quoted name, and what is not the file's fault
				.minus(setOf("name", "internal", "upload-lost"))
		problems shouldContainAll UploadProblem::class.sealedSubclasses.map { it.simpleName!! }.map(::code)

		help(language).ids() shouldContainAll
			Mode.entries.map { "goal-${it.code()}" } +
			Heuristic.entries.map { "method-${it.code()}" } +
			RuleFormat.entries.map { "format-${it.code}" } +
			problems.map { "refused-$it" }
	}

	/** `DuplicateColumns` has the code `duplicate-column-names`, so only what is common is compared. */
	private fun code(name: String) =
		when (name) {
			"DuplicateColumns" -> "duplicate-column-names"
			else -> name.replace(Regex("(?<=.)[A-Z]")) { "-${it.value}" }.lowercase()
		}

	@Test
	fun `both languages have the same sections, and the contents lead to each`() {
		val (english, polish) = Language.entries.map { help(it) }

		english.sections().shouldNotBeEmpty()
		polish.sections() shouldContainExactly english.sections()
		polish.ids() shouldContainExactly english.ids()
		for (page in listOf(english, polish)) {
			val contents = page.substringAfter("""id="contents"""").substringBefore("</nav>")
			Regex("""href="#([^"]+)"""").findAll(contents).map { it.groupValues[1] }.toList() shouldContainExactly
				page.sections()
		}
	}

	@ParameterizedTest
	@EnumSource
	fun `the page has no internal words, but for what is written in files`(language: Language) {
		InternalWords.shouldNotBeIn(help(language).replace(Regex("(?s)<(code|pre)[^>]*>.*?</\\1>"), " "))
	}

	@ParameterizedTest
	@EnumSource
	fun `the words are in alphabetical order`(language: Language) {
		val words = help(language).substringAfter("""<section id="words"""").substringBefore("</section>")
		Regex("<dt[^>]*>([^<]+)</dt>")
			.findAll(words)
			.map { it.groupValues[1] }
			.toList()
			.shouldNotBeEmpty()
			.shouldBeSortedWith(Collator.getInstance(language.locale)::compare)
	}

	@ParameterizedTest
	@EnumSource
	fun `the example is shown as a file of RSES that the app reads as the same`(language: Language) {
		LocaleContextHolder.setLocale(language.locale)
		val example = HelpExamples().current()

		help(language) shouldContain HtmlUtils.htmlEscape(example.tab)
		TabReader.open(example.tab.byteInputStream(), example.tab.length * 2, Charsets.UTF_8).use { table ->
			table.columns shouldBe example.columns
			table.rows().map { it.values }.toList() shouldBe example.rows
		}
	}

	@AfterEach
	fun english() = LocaleContextHolder.resetLocaleContext()

	@Test
	fun `the limits are the ones that are set`() {
		val page = help(Language.ENGLISH)
		for (limit in listOf("4 GB", "1 MB", "10 GB", "100 files", "24 hours", "5 of your searches")) {
			withClue(limit) { page.replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ") shouldContain limit }
		}
	}

	@Test
	fun `pages lead to the section that explains them`() {
		val sections = help(Language.ENGLISH).ids().toSet()

		fun leading(path: String) = Regex("""href="/help#([^"]+)"""").findAll(page(path)).map { it.groupValues[1] }.toSet()

		leading("/") shouldBe setOf("file", "methods")
		leading("/files/${file.key}") shouldBe setOf("methods")
		known(file.copy(status = DatasetStatus.FAILED, errorCode = "empty-file"))
		leading("/files/${file.key}") shouldBe setOf("refused")
		known(run.copy(status = RunStatus.SUCCEEDED))
		every { runs.statistics(ewa.id, run.id) } returns listOf(RunStatistics(1, 1, 1, 1, 1, 1, 1, 1))
		leading("/results/${run.key}") shouldBe setOf("formats", "result")
		sections shouldContainAll setOf("file", "methods", "refused", "formats", "result")
	}
}
