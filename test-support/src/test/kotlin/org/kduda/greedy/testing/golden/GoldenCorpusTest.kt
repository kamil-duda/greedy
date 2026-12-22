package org.kduda.greedy.testing.golden

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.io.path.extension
import kotlin.io.path.readText
import kotlin.io.path.relativeTo

class GoldenCorpusTest {
	private val corpus = GoldenCorpus.fromSystemProperties()
	private val cases = corpus.cases()

	@Test
	fun `the manifest has 1260 cases`() {
		cases.size shouldBe 1260
		cases.map { it.id }.toSet().size shouldBe 1260
	}

	@Test
	fun `no case is a legacy failure any more, each was given outputs or rejected by a registry change`() {
		cases.filter { it.error != null } shouldBe emptyList()

		fun registry(input: String) = cases.filter { it.input == input }.map { it.registry }.toSet()
		// legacy: NoSuchElementException, AnalysisException, UnsupportedOperationException
		registry("edge/empty-cells") shouldBe setOf(listOf(10))
		registry("edge/dotted-names") shouldBe setOf(listOf(11, 3))
		registry("edge/empty-file") shouldBe setOf(listOf(15))
	}

	@Test
	fun `the rejected inputs and their problems`() {
		cases.filter { it.rejected != null }.map { it.input to it.rejected }.toSet() shouldBe
			setOf(
				"edge/duplicate-names" to "duplicate-column-names",
				"edge/empty-file" to "empty-file",
				"edge/header-only" to "header-only",
			)
	}

	@Test
	fun `every case has outputs, a legacy failure or a rejection, and only one of them`() {
		for (case in cases) {
			val kinds = listOf(case.outputs.isNotEmpty(), case.error != null, case.rejected != null).count { it }
			withClue(case.id) { kinds shouldBe 1 }
		}
	}

	@Test
	fun `format errors occur only under csvm`() {
		val withErrors = cases.filter { it.formatErrors.isNotEmpty() }
		// 340 from the legacy run, plus edge/empty-cells dt (an empty rule set since registry #10), minus
		// edge/header-only (rejected, #15)
		withErrors.size shouldBe 335
		withErrors.flatMap { it.formatErrors.keys }.toSet() shouldBe setOf("csvm")
	}

	@Test
	fun `every output named in the manifest exists`() {
		var count = 0
		for (case in cases) {
			for (format in case.outputs.keys) {
				Files.isRegularFile(corpus.output(case, format)!!) shouldBe true
				count++
			}
			if ("csvm" !in case.outputs) corpus.output(case, "csvm") shouldBe null
		}
		// 3,350 from the legacy run; edge/empty-cells since registry #10 (dt rses and csv, is all three formats) and
		// edge/dotted-names since #11; without the rejected edge/duplicate-names (#11) and edge/header-only (#15)
		count shouldBe 3350 + 25 + 30 - 30 - 20
	}

	@Test
	fun `every nondeterministic input mode has an mcd tie`() {
		val nondeterministic = corpus.nondeterministicInputModes()
		nondeterministic.shouldNotBeEmpty()
		corpus.mcdTies() shouldContainAll nondeterministic
	}

	@Test
	fun `every golden rul file round-trips through the parser`() {
		val outputs = corpus.root.resolve("outputs")
		val files = Files.walk(outputs).use { stream -> stream.filter { it.extension == "rul" }.toList() }
		// 1,230 from the legacy run, plus edge/empty-cells' 10 since registry #10
		files.size shouldBe 1230
		for (file in files) {
			val content = file.readText()
			withClue(file.relativeTo(outputs)) { LegacyRul.render(LegacyRul.parse(content)) shouldBe content }
		}
	}

	@Test
	fun `every attribute of a golden rul file is a column of its input`() {
		var checked = 0
		for (case in cases.filter { it.outputs.isNotEmpty() }) {
			val header = InputTables.read(corpus.input(case.input)).columns.toSet()
			for (rule in LegacyRul.parse(corpus.output(case, "rses")!!.readText())) {
				withClue("${case.id}: $rule") {
					header shouldContain rule.decisionAttribute
					header shouldContainAll rule.conditions.map { it.attribute }
				}
				checked++
			}
		}
		checked shouldBeGreaterThan 0
	}

	@Test
	fun `every input reads into a rectangular table`() {
		val inputs = corpus.cases().map { it.input }.distinct()
		inputs.size shouldBe 126
		for (id in inputs.filter { it != "edge/empty-file" }) {
			val table = InputTables.read(corpus.input(id))
			table.columns.shouldNotBeEmpty()
			withClue(id) { table.rows.all { it.size == table.columns.size } shouldBe true }
		}
	}

	@Test
	fun `bom and crlf are dropped, empty cells stay empty, quotes are unescaped`() {
		InputTables.read(corpus.input("edge/bom-crlf")) shouldBe
			InputTable(listOf("a", "d"), listOf(listOf("1", "y"), listOf("2", "n")))
		InputTables.read(corpus.input("edge/empty-cells")).rows.first() shouldBe listOf("", "1", "y")
		InputTables.read(corpus.input("edge/quoted-values")).rows.take(2) shouldBe
			listOf(listOf("x,1", "p q", "y"), listOf("say \"hi\"", "p q", "n"))
	}

	@Test
	fun `an empty file is rejected`() {
		val path = corpus.input("edge/empty-file")
		shouldThrow<IllegalArgumentException> { InputTables.read(path) }.message shouldBe "empty file: $path"
	}
}
