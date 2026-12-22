package org.kduda.greedy.app.golden

import org.kduda.greedy.app.export.Condition
import org.kduda.greedy.app.export.LegacyFormat
import org.kduda.greedy.app.export.Rule
import org.kduda.greedy.testing.golden.GoldenCase
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.LegacyRul
import org.kduda.greedy.testing.golden.LegacyRule
import java.nio.file.Files

/** The golden corpus in the app's terms. */
object GoldenRules {
	/** The rules of a case's golden `.rul` file, in the file's order. */
	fun of(
		corpus: GoldenCorpus,
		case: GoldenCase,
	): List<Rule> {
		val rul = checkNotNull(corpus.output(case, "rses")) { "${case.id}: the manifest lists no .rul output" }
		return LegacyRul.parse(Files.readString(rul)).map(::toRule)
	}

	/** The format with this code in the manifest. */
	fun format(code: String): LegacyFormat =
		when (code) {
			"csv" -> LegacyFormat.CSV
			"csvm" -> LegacyFormat.CSV_WITH_METADATA
			"rses" -> LegacyFormat.RSES
			else -> throw IllegalArgumentException("unknown golden format: $code")
		}

	/** Legacy printed an empty cell as `null`; the new code holds it as `""`. */
	private fun toRule(rule: LegacyRule): Rule =
		Rule(
			rule.decisionAttribute,
			rule.conditions.map { Condition(it.attribute, fromLegacy(it.value)) },
			fromLegacy(rule.decision),
			rule.support,
		)

	private fun fromLegacy(value: String): String = if (value == "null") "" else value
}
