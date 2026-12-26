package org.kduda.greedy.app.export

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.kduda.greedy.testing.golden.LegacyCondition
import org.kduda.greedy.testing.golden.LegacyRule
import org.kduda.greedy.testing.rses.RsesColumn
import org.kduda.greedy.testing.rses.RsesRuleSetFile
import kotlin.random.Random

class RsesRuleSetTest {
	private fun written(
		name: String,
		attributes: List<RsesAttribute>,
		rules: RuleSet,
	): String = StringBuilder().also { RsesRuleSet.write(name, attributes, rules, it) }.toString()

	/** How [text] stands in a file as the name of a column and as a value. */
	private fun quoted(text: String): String {
		val file =
			written(
				"x",
				listOf(RsesAttribute(text, null), RsesAttribute("d", null)),
				RuleList(1, listOf(rule("d", text to "1"))),
			)
		val name = file.lines()[2].removePrefix(" ").removeSuffix(" symbolic")
		file shouldContain "($name=1)=>"
		return name
	}

	private fun rule(
		decided: String,
		vararg conditions: Pair<String, String>,
		decision: String = "y",
		support: Long = 1,
	) = Rule(decided, conditions.map { (name, value) -> Condition(name, value) }, decision, support)

	@Test
	fun `a rule set has the shape of the guide's`() {
		val attributes =
			listOf(RsesAttribute("temperature", 1), RsesAttribute("chest pain", null), RsesAttribute("disease", null))
		val rules =
			listOf(
				rule("disease", "temperature" to "38.7", "chest pain" to "", decision = "angina"),
				rule("disease", "temperature" to "36.6", decision = "no idea", support = 3),
			)

		written("lenses, dt, m", attributes, RuleList(2, rules)) shouldBe
			"""
			RULE_SET "lenses, dt, m"
			ATTRIBUTES 3
			 temperature numeric 1
			 "chest pain" symbolic
			 disease symbolic
			DECISION_VALUES 2
			angina
			"no idea"
			RULES 2
			(temperature=38.7)&("chest pain"=MISSING)=>(disease=angina[1]) 1
			(temperature=36.6)=>(disease="no idea"[3]) 3
			""".trimIndent() + "\n"
	}

	@Test
	fun `the decided column is the last, wherever it is in the file`() {
		val attributes = listOf(RsesAttribute("a", 0), RsesAttribute("b", 2), RsesAttribute("c", null))

		val file = RsesRuleSetFile.parse(written("x", attributes, RuleList(0, listOf(rule("a", "c" to "1", decision = "7")))))

		file.columns shouldBe listOf(RsesColumn("b", 2), RsesColumn("c", null), RsesColumn("a", 0))
		file.decisions shouldBe listOf("7")
	}

	@Test
	fun `no rules make a rule set too`() {
		val attributes = listOf(RsesAttribute("a", 0), RsesAttribute("d", null))

		written("x", attributes, RuleList(1, emptyList())) shouldBe
			"RULE_SET x\nATTRIBUTES 2\n a numeric 0\n d symbolic\nDECISION_VALUES 0\nRULES 0\n"
	}

	@Test
	fun `a text is in quotes where it could be read as something else`() {
		for (plain in listOf("a", "38.7", "-1", "ą", "a.b", "a-b", "<b>", "50%", "a/b")) quoted(plain) shouldBe plain
		for (sign in "()&=[]{},' \u00A0") withClue(sign) { quoted("a${sign}b") shouldBe "\"a${sign}b\"" }
		quoted("") shouldBe "\"\""
		quoted("say \"hi\"") shouldBe "'say \"hi\"'"
		quoted("it's \"it\"") shouldBe "\"it's 'it'\""
	}

	@Test
	fun `a line break cannot end a line of the file`() {
		quoted("a\nb") shouldBe "\"a b\""
		quoted("a\r\nb") shouldBe "\"a b\""
		quoted("a\rb\tc\u0085d\u2028e") shouldBe "\"a b c d e\""
	}

	@Test
	fun `whatever the names and values are, the rules read back are the same`() {
		val random = Random(20261226)
		val pieces =
			listOf(
				"a",
				"B",
				"1",
				" ",
				"\"",
				"'",
				")&(b=c",
				"=>",
				"[1]) 1",
				"{x,y}",
				"\n",
				"\r\n",
				"ą",
				"😀",
				"null",
				"=",
				"RULES 5",
			)

		fun text(from: Int = 0) = List(random.nextInt(from, 4)) { pieces.random(random) }.joinToString("")
		repeat(500) {
			val names = List(random.nextInt(2, 6)) { place -> "$place${text()}" }
			val attributes = names.map { RsesAttribute(it, if (random.nextBoolean()) random.nextInt(4) else null) }
			val decided = names.indices.random(random)
			val rules =
				List(random.nextInt(6)) {
					val conditions = (names.indices - decided).shuffled(random).take(random.nextInt(1, names.size))
					Rule(names[decided], conditions.map { Condition(names[it], text()) }, text(1), random.nextLong(1, 100))
				}

			val file = written(text(), attributes, RuleList(decided, rules))

			withClue(file) {
				val read = RsesRuleSetFile.parse(file)
				read.columns shouldBe
					(attributes - attributes[decided] + attributes[decided]).map { RsesColumn(inFile(it.name), it.digits) }
				read.rules shouldBe rules.map(::inFile)
			}
		}
	}

	private fun inFile(rule: Rule) =
		LegacyRule(
			rule.conditions.map { LegacyCondition(inFile(it.attribute), inFile(it.value)) },
			inFile(rule.decisionAttribute),
			inFile(rule.decision),
			rule.support,
		)

	/** What cannot be written: line breaks, and both kinds of quotes in one text. */
	private fun inFile(text: String): String =
		text.replace(Regex("\r?\n"), " ").let { if ('"' in it && '\'' in it) it.replace('"', '\'') else it }
}
