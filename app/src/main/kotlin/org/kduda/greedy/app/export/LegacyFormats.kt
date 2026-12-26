package org.kduda.greedy.app.export

/**
 * Writes rules in the legacy formats, byte for byte as the legacy app did, except that the csv formats quote a rule
 * that holds a comma, a quote or a line break (RFC 4180, registry #6). An empty value is printed as `null`. Rules are
 * written as they come, so a file of any size takes no memory.
 */
object LegacyFormats {
	/**
	 * Writes [rules] to [out] in [format], in the order given. Statistics of no rules are empty cells (registry #7).
	 * [RuleFormat.RSES] is none of these formats: it needs more than the rules.
	 */
	fun write(
		format: RuleFormat,
		rules: Sequence<Rule>,
		out: Appendable,
	) = when (format) {
		RuleFormat.CSV -> csv(rules, out)
		RuleFormat.CSV_WITH_METADATA -> csvWithMetadata(rules, out)
		RuleFormat.RSES_RULES_ONLY -> rses(rules, out)
		RuleFormat.RSES -> throw IllegalArgumentException("a complete rule set is written by RsesRuleSet")
	}

	private fun rses(
		rules: Sequence<Rule>,
		out: Appendable,
	) {
		for (rule in rules) {
			rule.conditions.joinTo(out, "&") { "(${it.attribute}=${printed(it.value)})" }
			out.append("=>(${rule.decisionAttribute}=${printed(rule.decision)}[${rule.support}]) ${rule.support}\n")
		}
	}

	private fun csv(
		rules: Sequence<Rule>,
		out: Appendable,
	) {
		var index = 0L
		for (rule in rules) {
			val conditions = rule.conditions.joinToString("") { "(${it.attribute} = ${printed(it.value)})" }
			out.append("${index++},${cell("$conditions -> ${printed(rule.decision)}")},${rule.conditions.size}\n")
		}
	}

	private fun csvWithMetadata(
		rules: Sequence<Rule>,
		out: Appendable,
	) {
		val coverage = Summary()
		val length = Summary()
		out.append("index,rule,coverage,length\n")
		for (rule in rules) {
			val conditions = rule.conditions.joinToString(" & ") { "(${it.attribute} = ${printed(it.value)})" }
			val text = "$conditions -> (${rule.decisionAttribute} = ${printed(rule.decision)})"
			out.append("${coverage.count},${cell(text)},${rule.support},${rule.conditions.size}\n")
			coverage.add(rule.support)
			length.add(rule.conditions.size.toLong())
		}
		out.append("coverage\nmin,avg,max\n$coverage\n")
		out.append("length\nmin,avg,max\n$length\n")
	}

	private fun printed(value: String): String = value.ifEmpty { "null" }

	/** [text] as one csv cell. */
	private fun cell(text: String): String = if (text.any { it in SPECIAL }) "\"${text.replace("\"", "\"\"")}\"" else text

	private const val SPECIAL = ",\"\r\n"

	/** Minimum, average and maximum of the values added; the average is a Float, as legacy computed it. */
	private class Summary {
		var count = 0L
			private set
		private var sum = 0L
		private var min = Long.MAX_VALUE
		private var max = Long.MIN_VALUE

		fun add(value: Long) {
			count++
			sum += value
			min = minOf(min, value)
			max = maxOf(max, value)
		}

		override fun toString(): String = if (count == 0L) ",," else "$min,${sum.toFloat() / count.toFloat()},$max"
	}
}
