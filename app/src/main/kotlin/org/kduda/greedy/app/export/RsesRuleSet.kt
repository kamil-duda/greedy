package org.kduda.greedy.app.export

/** A column as an RSES file declares it: with the [digits] after the point of its numbers, or null for text. */
data class RsesAttribute(
	val name: String,
	val digits: Int?,
)

/** Writes a rule set of RSES 2.2 as a complete `.rul` file (User's Guide, A.3; registry #8). */
object RsesRuleSet {
	/**
	 * Writes [rules] to [out] as rule set [name]. [attributes] are the columns of the file they were found in, in its
	 * order; RSES wants the decided one last.
	 */
	fun write(
		name: String,
		attributes: List<RsesAttribute>,
		rules: RuleSet,
		out: Appendable,
	) {
		val decided = attributes[rules.column]
		val conditions = attributes.filterIndexed { place, _ -> place != rules.column }
		out.append("RULE_SET ${text(name)}\nATTRIBUTES ${attributes.size}\n")
		for (attribute in conditions + decided) {
			val kind = if (attribute.digits == null) "symbolic" else "numeric ${attribute.digits}"
			out.append(" ${text(attribute.name)} $kind\n")
		}
		out.append("DECISION_VALUES ${rules.decisionCount}\n")
		rules.decisions { all -> all.forEach { out.append("${value(it)}\n") } }
		out.append("RULES ${rules.ruleCount}\n")
		rules.rules { all -> all.forEach { write(it, out) } }
	}

	private fun write(
		rule: Rule,
		out: Appendable,
	) {
		rule.conditions.joinTo(out, "&") { "(${text(it.attribute)}=${value(it.value)})" }
		out.append("=>(${text(rule.decisionAttribute)}=${value(rule.decision)}[${rule.support}]) ${rule.support}\n")
	}

	private fun value(value: String): String = if (value.isEmpty()) "MISSING" else text(value)

	/**
	 * [text] in quotes where RSES could take it for something else. It has two kinds of quotes and no way to write a quote
	 * inside the same kind, nor a line break: of a text with both kinds the double ones become single, and a line break
	 * becomes a space.
	 */
	private fun text(text: String): String {
		val line = text.replace(BREAK, " ")
		return when {
			line.isNotEmpty() && line.none { it.isWhitespace() || it in SIGNS } -> line
			'"' !in line -> "\"$line\""
			'\'' !in line -> "'$line'"
			else -> "\"${line.replace('"', '\'')}\""
		}
	}

	private const val SIGNS = "()&=[]{},\"'"

	/** Also what some readers take for the end of a line, and other characters that do nothing but control. */
	private val BREAK = Regex("\r\n|[\\p{Cntrl}\\u0080-\\u009F\\u2028\\u2029]")
}
