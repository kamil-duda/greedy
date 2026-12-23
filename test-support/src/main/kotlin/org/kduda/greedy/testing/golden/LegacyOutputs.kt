package org.kduda.greedy.testing.golden

/**
 * The legacy output formats, a port of legacy `ToStringParser` over [LegacyRule]s: values are printed verbatim, so an
 * empty value is already `null`. Indices count from 0 in the order given, across decision attributes. The csv formats
 * put a rule that holds a comma, a quote or a line break in quotes (registry #6).
 */
object LegacyOutputs {
	/** `.rul` rule lines, as [LegacyRul.render]. */
	fun rses(rules: List<LegacyRule>): String = LegacyRul.render(rules)

	/** `index,(a = v)(b = w) -> decision,length` per rule. */
	fun csv(rules: List<LegacyRule>): String =
		rules
			.mapIndexed { index, rule ->
				val conditions = rule.conditions.joinToString("") { "(${it.attribute} = ${it.value})" }
				"$index,${quoted("$conditions -> ${rule.decision}")},${rule.conditions.size}\n"
			}.joinToString("")

	/**
	 * A header, `index,(a = v) & (b = w) -> (dec = decision),support,length` per rule, then the minimum, average and
	 * maximum of support and length. Averages are Float, as legacy computed them.
	 *
	 * @throws UnsupportedOperationException for no rules, as legacy's `min` of an empty collection did
	 */
	fun csvWithMetadata(rules: List<LegacyRule>): String {
		if (rules.isEmpty()) throw UnsupportedOperationException("empty.min")
		val lines =
			rules.mapIndexed { index, rule ->
				val conditions = rule.conditions.joinToString(" & ") { "(${it.attribute} = ${it.value})" }
				val text = quoted("$conditions -> (${rule.decisionAttribute} = ${rule.decision})")
				"$index,$text,${rule.support},${rule.conditions.size}\n"
			}
		return "index,rule,coverage,length\n" + lines.joinToString("") +
			statistics("coverage", rules.map { it.support }) +
			statistics("length", rules.map { it.conditions.size.toLong() })
	}

	private val needsQuotes = Regex("[,\"\r\n]")

	private fun quoted(cell: String): String =
		if (needsQuotes.containsMatchIn(cell)) cell.split('"').joinToString("\"\"", "\"", "\"") else cell

	private fun statistics(
		name: String,
		values: List<Long>,
	): String {
		val average = values.sum().toFloat() / values.size.toFloat()
		return "$name\nmin,avg,max\n${values.min()},$average,${values.max()}\n"
	}
}
