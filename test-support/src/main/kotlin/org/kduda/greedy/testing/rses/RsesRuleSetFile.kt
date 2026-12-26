package org.kduda.greedy.testing.rses

import org.kduda.greedy.testing.golden.LegacyCondition
import org.kduda.greedy.testing.golden.LegacyRule

/** A column in an RSES file: with the [digits] after the point of its numbers, or null for text. */
data class RsesColumn(
	val name: String,
	val digits: Int?,
)

/**
 * A rule set of RSES 2.2 (User's Guide, A.3), read strictly. A missing value is the empty text, unlike a quoted `""`.
 */
data class RsesRuleSetFile(
	val name: String,
	val columns: List<RsesColumn>,
	val decisions: List<String>,
	val rules: List<LegacyRule>,
) {
	companion object {
		private val KIND = Regex("symbolic|numeric (\\d+)")

		/** Fails when a count does not match, a rule names an unknown column or anything is left over. */
		fun parse(content: String): RsesRuleSetFile {
			val lines = Lines(content)
			val name = lines.header("RULE_SET").text()
			val columns = List(lines.count("ATTRIBUTES")) { column(lines.next()) }
			val decisions = List(lines.count("DECISION_VALUES")) { Scanner(lines.next()).run { text().also { end() } } }
			val rules = List(lines.count("RULES")) { rule(lines.next()) }
			lines.end()
			val names = columns.map { it.name }
			for (rule in rules) {
				check(rule.decisionAttribute == names.last()) { "it decides another column: $rule" }
				check(names.dropLast(1).containsAll(rule.conditions.map { it.attribute })) { "an unknown column: $rule" }
				check(rule.decision in decisions) { "an unknown decision: $rule" }
			}
			return RsesRuleSetFile(name, columns, decisions, rules)
		}

		private fun column(line: String): RsesColumn {
			check(line.startsWith(" ")) { "a column is indented: $line" }
			val scanner = Scanner(line.drop(1))
			val name = scanner.text()
			val kind = checkNotNull(KIND.matchEntire(scanner.rest().trim())) { "no kind of values: $line" }
			return RsesColumn(name, kind.groupValues[1].toIntOrNull())
		}

		private fun rule(line: String): LegacyRule {
			val scanner = Scanner(line)
			val conditions = mutableListOf<LegacyCondition>()
			do {
				scanner.expect("(")
				val attribute = scanner.text()
				scanner.expect("=")
				conditions += LegacyCondition(attribute, scanner.text())
				scanner.expect(")")
			} while (scanner.skip("&"))
			scanner.expect("=>(")
			val decided = scanner.text()
			scanner.expect("=")
			val decision = scanner.text()
			scanner.expect("[")
			val support = scanner.text()
			scanner.expect("]) $support")
			scanner.end()
			return LegacyRule(conditions, decided, decision, support.toLong())
		}
	}

	private class Lines(
		content: String,
	) {
		private val rest = content.removeSuffix("\n").split("\n").iterator()

		fun next(): String = rest.next()

		fun header(keyword: String): Scanner = Scanner(next()).also { it.expect("$keyword ") }

		fun count(keyword: String): Int = header(keyword).rest().toInt()

		fun end() = check(!rest.hasNext()) { "more lines than announced" }
	}

	private class Scanner(
		private val line: String,
	) {
		private var place = 0

		/** A name or a value: in quotes of either kind, or up to the next space or sign. `MISSING` gives an empty text. */
		fun text(): String {
			val quote = line[place].takeIf { it in "\"'" }
			val end = if (quote != null) line.indexOf(quote, place + 1) else endOfWord()
			check(end > place) { "no text at $place of: $line" }
			val text = line.substring(if (quote != null) place + 1 else place, end)
			place = if (quote != null) end + 1 else end
			return if (quote == null && text == "MISSING") "" else text
		}

		private fun endOfWord(): Int =
			(place until line.length).firstOrNull { line[it].isWhitespace() || line[it] in "()&=[]{},\"'" } ?: line.length

		fun expect(sign: String) = check(skip(sign)) { "no $sign at $place of: $line" }

		fun skip(sign: String): Boolean = line.startsWith(sign, place).also { if (it) place += sign.length }

		fun rest(): String = line.substring(place).also { place = line.length }

		fun end() = check(place == line.length) { "something is left at $place of: $line" }
	}
}
