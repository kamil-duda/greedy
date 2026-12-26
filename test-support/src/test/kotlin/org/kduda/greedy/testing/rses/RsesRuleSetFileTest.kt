package org.kduda.greedy.testing.rses

import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.testing.golden.LegacyCondition
import org.kduda.greedy.testing.golden.LegacyRule

class RsesRuleSetFileTest {
	/** From figure A.3 of the guide, with fewer rules. */
	private val demo =
		"""
		RULE_SET Demo
		ATTRIBUTES 3
		 temperature numeric 1
		 "head ache" numeric 0
		 disease symbolic
		DECISION_VALUES 2
		angina
		'the "flu"'
		RULES 2
		(temperature=38.7)&("head ache"=7)=>(disease=angina[1]) 1
		("head ache"=MISSING)=>(disease='the "flu"'[2]) 2
		""".trimIndent() + "\n"

	@Test
	fun `a rule set is read with its columns, decisions and rules`() {
		RsesRuleSetFile.parse(demo) shouldBe
			RsesRuleSetFile(
				"Demo",
				listOf(RsesColumn("temperature", 1), RsesColumn("head ache", 0), RsesColumn("disease", null)),
				listOf("angina", "the \"flu\""),
				listOf(
					LegacyRule(
						listOf(LegacyCondition("temperature", "38.7"), LegacyCondition("head ache", "7")),
						"disease",
						"angina",
						1,
					),
					LegacyRule(listOf(LegacyCondition("head ache", "")), "disease", "the \"flu\"", 2),
				),
			)
	}

	@Test
	fun `what does not fit together fails`() {
		val changes =
			listOf(
				"RULES 2" to "RULES 1",
				"RULES 2" to "RULES 3",
				"ATTRIBUTES 3" to "ATTRIBUTES 2",
				"DECISION_VALUES 2" to "DECISION_VALUES 1",
				"[1]) 1" to "[1]) 2",
				"(temperature=" to "(temp=",
				"=angina[" to "=cold[",
				"(\"head ache\"=7)" to "(head ache=7)",
				" disease symbolic" to " disease",
				" disease symbolic" to "disease symbolic",
			)
		for ((from, to) in changes) {
			withClue("$from -> $to") { shouldThrowAny { RsesRuleSetFile.parse(demo.replace(from, to)) } }
		}
	}
}
