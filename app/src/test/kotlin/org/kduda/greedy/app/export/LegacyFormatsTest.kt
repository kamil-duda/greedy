package org.kduda.greedy.app.export

import de.siegmar.fastcsv.reader.CsvReader
import de.siegmar.fastcsv.reader.FieldMismatchStrategy
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldNotBeInstanceOf
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.export.LegacyFormat.CSV
import org.kduda.greedy.app.export.LegacyFormat.CSV_WITH_METADATA
import org.kduda.greedy.app.export.LegacyFormat.RSES

/**
 * Port of the legacy `OutputFormatTest`: the exact text of the three legacy rule formats. The expected text is the
 * legacy one, verbatim; where legacy is to change, the test name gives the registry entry and the phase.
 */
class LegacyFormatsTest {
	private val twoRules =
		listOf(
			Rule("D", listOf(Condition("B", "0"), Condition("A", "0")), "y", 1),
			Rule("D", listOf(Condition("A", "1")), "n", 1),
		)

	private fun write(
		format: LegacyFormat,
		rules: List<Rule>,
	): String = StringBuilder().also { LegacyFormats.write(format, rules.asSequence(), it) }.toString()

	@Test
	fun `rses writes conditions in stored order and support twice`() {
		write(RSES, twoRules) shouldBe "(B=0)&(A=0)=>(D=y[1]) 1\n(A=1)=>(D=n[1]) 1\n"
	}

	@Test
	fun `csv concatenates conditions without separator and omits the decision name`() {
		write(CSV, twoRules) shouldBe "0,(B = 0)(A = 0) -> y,2\n1,(A = 1) -> n,1\n"
	}

	@Test
	fun `csv with metadata adds coverage and length statistics`() {
		write(CSV_WITH_METADATA, twoRules) shouldBe
			"index,rule,coverage,length\n" +
			"0,(B = 0) & (A = 0) -> (D = y),1,2\n" +
			"1,(A = 1) -> (D = n),1,1\n" +
			"coverage\nmin,avg,max\n1,1.0,1\n" +
			"length\nmin,avg,max\n1,1.5,2\n"
	}

	@Test
	fun `the index continues across decision attributes`() {
		val twoAttributes =
			listOf(
				Rule("B", listOf(Condition("A", "0")), "x", 1),
				Rule("A", listOf(Condition("B", "x")), "0", 1),
			)

		write(CSV, twoAttributes) shouldBe "0,(A = 0) -> x,1\n1,(B = x) -> 0,1\n"
	}

	@Test
	fun `csv quotes a rule that holds a comma, a quote or a line break (registry #6)`() {
		fun csv(value: String) = write(CSV, listOf(Rule("D", listOf(Condition("A", value)), "y", 1)))

		csv("a,b") shouldBe "0,\"(A = a,b) -> y\",1\n"
		csv("say \"hi\"") shouldBe "0,\"(A = say \"\"hi\"\") -> y\",1\n"
		csv("two\nlines") shouldBe "0,\"(A = two\nlines) -> y\",1\n"
		csv("old\rmac") shouldBe "0,\"(A = old\rmac) -> y\",1\n"
		csv("x,=1+1") shouldBe "0,\"(A = x,=1+1) -> y\",1\n"
		csv("a;b") shouldBe "0,(A = a;b) -> y,1\n"
	}

	@Test
	fun `csv with metadata quotes a rule for its attribute names and its decision too (registry #6)`() {
		val rules =
			listOf(
				Rule("D", listOf(Condition("size, cm", "1")), "y", 1),
				Rule("D", listOf(Condition("A", "1")), "n,o", 1),
				Rule("the \"D\"", listOf(Condition("A", "1")), "n", 1),
			)

		write(CSV_WITH_METADATA, rules).lines().subList(0, 4) shouldBe
			listOf(
				"index,rule,coverage,length",
				"0,\"(size, cm = 1) -> (D = y)\",1,1",
				"1,\"(A = 1) -> (D = n,o)\",1,1",
				"2,\"(A = 1) -> (the \"\"D\"\" = n)\",1,1",
			)
	}

	@Test
	fun `a csv reader finds the rule in one cell, whatever its values hold (registry #6)`() {
		val value = "x,=1+1\r\n\"quoted\", ;tab\t"
		val rules = listOf(Rule("D", listOf(Condition("A", value), Condition("B", "2")), "y", 7))

		records(write(CSV, rules)) shouldBe listOf(listOf("0", "(A = $value)(B = 2) -> y", "2"))
		records(write(CSV_WITH_METADATA, rules))[1] shouldBe listOf("0", "(A = $value) & (B = 2) -> (D = y)", "7", "2")
	}

	@Test
	fun `rses quotes nothing`() {
		write(RSES, listOf(Rule("D", listOf(Condition("A", "a,\"b\"")), "y", 1))) shouldBe "(A=a,\"b\")=>(D=y[1]) 1\n"
	}

	/** Every record of [csv]; the statistics after the rules have fewer cells. */
	private fun records(csv: String): List<List<String>> =
		CsvReader
			.builder()
			.missingFieldStrategy(FieldMismatchStrategy.IGNORE)
			.extraFieldStrategy(FieldMismatchStrategy.IGNORE)
			.ofCsvRecord(csv)
			.use { reader -> reader.map { it.fields.toList() } }

	@Test
	fun `csv with metadata fails on an empty rule set (registry #7, Phase 7)`() {
		// legacy: min of an empty collection; the stub's NotImplementedError is not that failure
		shouldThrowAny { write(CSV_WITH_METADATA, emptyList()) }.shouldNotBeInstanceOf<NotImplementedError>()
	}

	@Test
	fun `rses and csv of no rules are empty`() {
		write(RSES, emptyList()) shouldBe ""
		write(CSV, emptyList()) shouldBe ""
	}

	@Test
	fun `rses prints an empty condition value as null, as legacy did`() {
		write(RSES, listOf(Rule("D", listOf(Condition("A", "")), "y", 1))) shouldBe "(A=null)=>(D=y[1]) 1\n"
	}
}
