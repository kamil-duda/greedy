package org.kduda.greedy.testing.golden

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.io.path.readText

/** The legacy formats, as in the app's `LegacyFormatsTest`, then every golden output written again from its `.rul`. */
class LegacyOutputsTest {
	private val twoRules =
		listOf(
			LegacyRule(listOf(LegacyCondition("B", "0"), LegacyCondition("A", "0")), "D", "y", 1),
			LegacyRule(listOf(LegacyCondition("A", "1")), "D", "n", 1),
		)

	@Test
	fun `rses writes conditions in stored order and support twice`() {
		LegacyOutputs.rses(twoRules) shouldBe "(B=0)&(A=0)=>(D=y[1]) 1\n(A=1)=>(D=n[1]) 1\n"
	}

	@Test
	fun `csv concatenates conditions without separator and omits the decision name`() {
		LegacyOutputs.csv(twoRules) shouldBe "0,(B = 0)(A = 0) -> y,2\n1,(A = 1) -> n,1\n"
	}

	@Test
	fun `csv with metadata adds coverage and length statistics`() {
		LegacyOutputs.csvWithMetadata(twoRules) shouldBe
			"index,rule,coverage,length\n" +
			"0,(B = 0) & (A = 0) -> (D = y),1,2\n" +
			"1,(A = 1) -> (D = n),1,1\n" +
			"coverage\nmin,avg,max\n1,1.0,1\n" +
			"length\nmin,avg,max\n1,1.5,2\n"
	}

	@Test
	fun `averages are printed as a Float`() {
		val threeRules = twoRules + LegacyRule(listOf(LegacyCondition("C", "2")), "D", "n", 2)
		LegacyOutputs.csvWithMetadata(threeRules).lines() shouldBe
			listOf(
				"index,rule,coverage,length",
				"0,(B = 0) & (A = 0) -> (D = y),1,2",
				"1,(A = 1) -> (D = n),1,1",
				"2,(C = 2) -> (D = n),2,1",
				"coverage",
				"min,avg,max",
				"1,1.3333334,2",
				"length",
				"min,avg,max",
				"1,1.3333334,2",
				"",
			)
	}

	@Test
	fun `the index continues across decision attributes`() {
		val twoAttributes =
			listOf(
				LegacyRule(listOf(LegacyCondition("A", "0")), "B", "x", 1),
				LegacyRule(listOf(LegacyCondition("B", "x")), "A", "0", 1),
			)

		LegacyOutputs.csv(twoAttributes) shouldBe "0,(A = 0) -> x,1\n1,(B = x) -> 0,1\n"
	}

	@Test
	fun `the csv formats quote a rule that holds a comma, a quote or a line break (registry #6)`() {
		val rules =
			listOf("a,b", "say \"hi\"", "two\nlines", "a;b").map { LegacyRule(listOf(LegacyCondition("A", it)), "D", "y", 1) }

		LegacyOutputs.csv(rules) shouldBe
			"0,\"(A = a,b) -> y\",1\n1,\"(A = say \"\"hi\"\") -> y\",1\n2,\"(A = two\nlines) -> y\",1\n3,(A = a;b) -> y,1\n"
		LegacyOutputs.csvWithMetadata(rules.take(2)).lines().subList(1, 3) shouldBe
			listOf("0,\"(A = a,b) -> (D = y)\",1,1", "1,\"(A = say \"\"hi\"\") -> (D = y)\",1,1")
	}

	@Test
	fun `rses and csv of no rules are empty, and csv with metadata fails as legacy's min did`() {
		LegacyOutputs.rses(emptyList()) shouldBe ""
		LegacyOutputs.csv(emptyList()) shouldBe ""
		shouldThrow<UnsupportedOperationException> { LegacyOutputs.csvWithMetadata(emptyList()) }
	}

	@Test
	fun `every golden output is written again from the rules of its rul file`() {
		val corpus = GoldenCorpus.fromSystemProperties()
		var checked = 0
		for (case in corpus.cases().filter { it.outputs.isNotEmpty() }) {
			val rules = LegacyRul.parse(corpus.output(case, "rses")!!.readText())
			for ((format, file) in case.outputs) {
				val written =
					when (format) {
						"rses" -> LegacyOutputs.rses(rules)
						"csv" -> LegacyOutputs.csv(rules)
						"csvm" -> LegacyOutputs.csvWithMetadata(rules)
						else -> error("unknown format $format")
					}
				withClue("${case.id} $format") {
					GoldenFiles.normalize(file, written) shouldBe
						GoldenFiles.normalize(file, corpus.output(case, format)!!.readText())
				}
				checked++
			}
			for ((format, exception) in case.formatErrors) {
				withClue("${case.id} $format") {
					format shouldBe "csvm"
					val thrown = runCatching { LegacyOutputs.csvWithMetadata(rules) }.exceptionOrNull()
					thrown?.javaClass?.name shouldBe exception
				}
			}
		}
		// 3,350 from the legacy run, plus edge/empty-cells' 25 since registry #10
		checked shouldBe 3355
	}
}
