package org.kduda.greedy.app.web

import org.kduda.greedy.app.export.Condition
import org.kduda.greedy.app.export.LegacyFormats
import org.kduda.greedy.app.export.RsesAttribute
import org.kduda.greedy.app.export.RsesRuleSet
import org.kduda.greedy.app.export.Rule
import org.kduda.greedy.app.export.RuleFormat
import org.kduda.greedy.app.export.RuleList
import org.kduda.greedy.rules.Heuristic
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Component

/** A row of the example while a rule is built: its decision, and whether the conditions so far have left it. */
class ExampleRow(
	val decision: String,
	val isLeft: Boolean,
)

/** What a way to choose conditions finds in the example. */
class ExampleResult(
	val rules: List<RuleLine>,
	val count: String,
	val length: String,
	val coverage: String,
)

/**
 * The small file that the help page explains everything with, and what the app finds in it: eight days, and which of
 * them were good for a trip. A rule is known by a row it describes and the columns of its conditions, so that it reads
 * right in every language.
 */
class HelpExample(
	val address: String,
	/** What it is called when it is saved, without `.csv`. */
	val name: String,
	/** The file as it is. */
	val file: String,
) {
	private val cells = file.trimEnd().lines().map { it.split(",") }
	val columns: List<String> = cells.first()
	val rows: List<List<String>> = cells.drop(1)

	/** The same as a data file of RSES. */
	val tab: String =
		buildString {
			append("TABLE $name\nATTRIBUTES ${columns.size}\n")
			columns.forEach { append(" $it symbolic\n") }
			append("OBJECTS ${rows.size}\n")
			rows.forEach { append(" ${it.joinToString(" ")}\n") }
		}

	/** The rule that is built condition by condition: at the weekend, with little wind. */
	val rule: RuleLine = RuleLine.of(rule(RAINY_WEEKEND, listOf(DAY, WIND)))

	/** The rows before the first condition of [rule] and after each. */
	val steps: List<List<ExampleRow>> =
		listOf(emptyList(), listOf(DAY), listOf(DAY, WIND)).map { conditions ->
			rows.map { ExampleRow(it.last(), isLeft = agree(it, rows[RAINY_WEEKEND], conditions)) }
		}

	/** One of the rules for a column other than the last. */
	val otherColumn: RuleLine = RuleLine.of(rule(RAINY_WEEKEND, listOf(TRIP), decides = WIND))

	/** By the code of the way to choose conditions. */
	val results: Map<String, ExampleResult> =
		Heuristic.entries.associate { heuristic ->
			val rules = found(heuristic)
			heuristic.code() to
				ExampleResult(
					rules = rules.sortedByDescending { it.support }.map(RuleLine::of),
					count = Readable.number(rules.size.toLong()),
					length = Readable.decimal(rules.map { it.conditions.size }.average()),
					coverage = Readable.decimal(rules.map { it.support }.average()),
				)
		}

	/** The rules of [Heuristic.M] as they are saved, by the code of the format. */
	val saved: Map<String, String> =
		RuleFormat.entries.associate { format ->
			val rules = found(Heuristic.M).sortedWith(asSaved())
			format.code to
				buildString {
					if (format == RuleFormat.RSES) {
						RsesRuleSet.write("$name, dt, m", columns.map { RsesAttribute(it, null) }, RuleList(TRIP, rules), this)
					} else {
						LegacyFormats.write(format, rules.asSequence(), this)
					}
				}
		}

	/** By decision, then by the places of the conditions' columns. */
	private fun asSaved() =
		compareBy<Rule> { it.decision }
			.thenBy { columns.indexOf(it.conditions.first().attribute) }
			.thenBy { it.conditions.size }

	private fun found(heuristic: Heuristic) =
		when (heuristic) {
			Heuristic.M -> {
				listOf(
					rule(SUNNY, listOf(WEATHER)),
					rule(CLOUDY_WEEKEND, listOf(WEATHER, TEMPERATURE)),
					rule(RAINY_WEEKEND, listOf(DAY, WIND)),
					rule(WINDY, listOf(WIND)),
					rule(COLD, listOf(TEMPERATURE)),
				)
			}

			Heuristic.RM -> {
				listOf(
					rule(SUNNY, listOf(WEATHER)),
					rule(CLOUDY_WEEKEND, listOf(DAY, WEATHER)),
					rule(RAINY_WEEKEND, listOf(DAY, WIND)),
					rule(WINDY, listOf(WIND)),
					rule(COLD, listOf(TEMPERATURE)),
				)
			}

			Heuristic.MAX_COV -> {
				listOf(
					rule(SUNNY, listOf(TEMPERATURE, WIND)),
					rule(WINDY, listOf(WEATHER, WIND)),
					rule(COLD, listOf(DAY)),
					rule(RAINY_WEEKDAY, listOf(WEATHER, DAY)),
				)
			}

			Heuristic.POLY -> {
				listOf(
					rule(SUNNY, listOf(DAY, WIND)),
					rule(WINDY, listOf(WEATHER, WIND)),
					rule(COLD, listOf(DAY)),
				)
			}

			Heuristic.LOG -> {
				listOf(
					rule(SUNNY, listOf(DAY, WIND)),
					rule(WINDY, listOf(WIND)),
					rule(COLD, listOf(DAY)),
				)
			}
		}

	/** The rule with the values that [row] has in [conditions], which decides what it has in the column [decides]. */
	private fun rule(
		row: Int,
		conditions: List<Int>,
		decides: Int = TRIP,
	) = Rule(
		columns[decides],
		conditions.map { Condition(columns[it], rows[row][it]) },
		rows[row][decides],
		rows.count { agree(it, rows[row], conditions) }.toLong(),
	)

	private fun agree(
		one: List<String>,
		other: List<String>,
		columns: List<Int>,
	) = columns.all { one[it] == other[it] }

	private companion object {
		const val WEATHER = 0
		const val TEMPERATURE = 1
		const val WIND = 2
		const val DAY = 3
		const val TRIP = 4

		// rows, by what stands out
		const val SUNNY = 0
		const val CLOUDY_WEEKEND = 1
		const val RAINY_WEEKEND = 2
		const val WINDY = 3
		const val COLD = 5
		const val RAINY_WEEKDAY = 6
	}
}

/** The example in each language. */
@Component
class HelpExamples {
	private val files =
		Language.entries.associateWith { language ->
			val address = "/assets/example-${language.code}.csv"
			address to ClassPathResource("static$address").getContentAsString(Charsets.UTF_8)
		}

	/** In the language of the request, whose way to write numbers it has. */
	fun current(): HelpExample {
		val language = Language.current()
		val (address, file) = files.getValue(language)
		return HelpExample(address, if (language == Language.POLISH) "przykład" else "example", file)
	}
}
