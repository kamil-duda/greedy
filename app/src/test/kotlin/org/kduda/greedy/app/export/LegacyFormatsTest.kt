package org.kduda.greedy.app.export

import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldNotBeInstanceOf
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.export.LegacyFormat.CSV
import org.kduda.greedy.app.export.LegacyFormat.CSV_WITH_METADATA
import org.kduda.greedy.app.export.LegacyFormat.RSES
import org.kduda.greedy.testing.Pending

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
	@Pending("Phase 4")
	fun `rses writes conditions in stored order and support twice`() {
		write(RSES, twoRules) shouldBe "(B=0)&(A=0)=>(D=y[1]) 1\n(A=1)=>(D=n[1]) 1\n"
	}

	@Test
	@Pending("Phase 4")
	fun `csv concatenates conditions without separator and omits the decision name`() {
		write(CSV, twoRules) shouldBe "0,(B = 0)(A = 0) -> y,2\n1,(A = 1) -> n,1\n"
	}

	@Test
	@Pending("Phase 4")
	fun `csv with metadata adds coverage and length statistics`() {
		write(CSV_WITH_METADATA, twoRules) shouldBe
			"index,rule,coverage,length\n" +
			"0,(B = 0) & (A = 0) -> (D = y),1,2\n" +
			"1,(A = 1) -> (D = n),1,1\n" +
			"coverage\nmin,avg,max\n1,1.0,1\n" +
			"length\nmin,avg,max\n1,1.5,2\n"
	}

	@Test
	@Pending("Phase 4")
	fun `the index continues across decision attributes`() {
		val twoAttributes =
			listOf(
				Rule("B", listOf(Condition("A", "0")), "x", 1),
				Rule("A", listOf(Condition("B", "x")), "0", 1),
			)

		write(CSV, twoAttributes) shouldBe "0,(A = 0) -> x,1\n1,(B = x) -> 0,1\n"
	}

	@Test
	@Pending("Phase 4")
	fun `csv does not quote values containing commas (registry #6, Phase 7)`() {
		write(CSV, listOf(Rule("D", listOf(Condition("A", "a,b")), "y", 1))) shouldBe "0,(A = a,b) -> y,1\n"
	}

	@Test
	@Pending("Phase 4")
	fun `csv with metadata fails on an empty rule set (registry #7, Phase 7)`() {
		// legacy: min of an empty collection; the stub's NotImplementedError is not that failure
		shouldThrowAny { write(CSV_WITH_METADATA, emptyList()) }.shouldNotBeInstanceOf<NotImplementedError>()
	}

	@Test
	@Pending("Phase 4")
	fun `rses and csv of no rules are empty`() {
		write(RSES, emptyList()) shouldBe ""
		write(CSV, emptyList()) shouldBe ""
	}

	@Test
	@Pending("Phase 4")
	fun `rses prints an empty condition value as null, as legacy did`() {
		write(RSES, listOf(Rule("D", listOf(Condition("A", "")), "y", 1))) shouldBe "(A=null)=>(D=y[1]) 1\n"
	}
}
