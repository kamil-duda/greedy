package org.kduda.greedy.app.web

import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.runs.Run
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.RunStatistics
import org.kduda.greedy.app.runs.RunStatus
import org.springframework.stereotype.Component
import java.util.UUID

/** An average, and how far it reaches on a scale from zero to the [largest] of those beside it. */
class Bar(
	val value: Double,
	val largest: Double,
) {
	val text = Readable.decimal(value)
}

/** One way to find rules, and what they are like; [length] and [coverage] are null when it found none. */
class ComparedResult(
	val key: UUID,
	val heuristic: String,
	val rules: String,
	val length: Bar?,
	val coverage: Bar?,
)

/** The results of searches for the same thing. */
class Comparison(
	val mode: String,
	val results: List<ComparedResult>,
)

/** Sets the results of a file side by side. */
@Component
class Comparisons(
	private val runs: RunRepository,
	private val texts: Texts,
) {
	private class Averages(
		val run: Run,
		statistics: List<RunStatistics>,
	) {
		val rules = statistics.sumOf { it.rules }
		val length = average(statistics.sumOf { it.lengthSum })
		val coverage = average(statistics.sumOf { it.coverageSum })

		/** Null when there are no rules. */
		private fun average(sum: Long): Double? = if (rules == 0L) null else sum.toDouble() / rules
	}

	/** The finished results of [dataset], a comparison for each thing that was looked for. */
	fun of(dataset: Dataset): List<Comparison> =
		finished(runs.all(dataset.owner).filter { it.dataset == dataset.id }).map { same ->
			val averages = same.map { Averages(it, runs.statistics(it.owner, it.id)) }
			val longest = averages.maxOf { it.length ?: 0.0 }
			val widest = averages.maxOf { it.coverage ?: 0.0 }
			Comparison(
				texts.name(same.first().mode),
				averages.map {
					ComparedResult(
						key = it.run.key,
						heuristic = texts.name(it.run.heuristic),
						rules = Readable.number(it.rules),
						length = it.length?.let { length -> Bar(length, longest) },
						coverage = it.coverage?.let { coverage -> Bar(coverage, widest) },
					)
				},
			)
		}

	companion object {
		/** Whether two of [results], which belong to one file, can be compared. */
		fun arePossible(results: List<Run>): Boolean = finished(results).any { it.size > 1 }

		/**
		 * The finished ones of [results], those that looked for the same thing together, in the order in which people
		 * choose. The same search always finds the same, so only the newest of its results counts.
		 */
		private fun finished(results: List<Run>): List<List<Run>> =
			results
				.filter { it.status == RunStatus.SUCCEEDED }
				.sortedByDescending { it.id.value }
				.distinctBy { it.mode to it.heuristic }
				.sortedBy { it.heuristic }
				.groupBy { it.mode }
				.toSortedMap()
				.values
				.toList()
	}
}
