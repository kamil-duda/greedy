package org.kduda.greedy.app.web

import org.kduda.greedy.app.accounts.AccountProblem
import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.export.FormatUnavailable
import org.kduda.greedy.app.export.LegacyFormat
import org.kduda.greedy.app.runs.Run
import org.kduda.greedy.app.runs.RunStatus
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.context.MessageSource
import org.springframework.stereotype.Component

/** The sentences for what the app has codes for, in the language of the request. */
@Component
class Texts(
	private val messages: MessageSource,
) {
	fun of(problem: AccountProblem): String = text("account.${problem.code}", problem.args)

	fun of(refusal: LimitReached): String =
		text("limit.${refusal.limit.name.lowercase().replace('_', '-')}", listOf(refusal.maximum))

	fun of(refusal: FormatUnavailable): String = text("format.${refusal.format.code}.unavailable")

	/** A [Mode], [Heuristic] or [LegacyFormat] in a few words. */
	fun name(choice: Enum<*>): String = text("${key(choice)}.name")

	fun explanation(choice: Enum<*>): String = text("${key(choice)}.explanation")

	/** Where the file is on its way, or why it was refused. */
	fun state(dataset: Dataset): String =
		if (dataset.status == DatasetStatus.FAILED) {
			problem(checkNotNull(dataset.errorCode), dataset.errorArgs)
		} else {
			text("file.state.${dataset.status}")
		}

	/** Where the search [run] in [dataset] is, or how it ended: with [rules] rules, or why without. */
	fun state(
		run: Run,
		dataset: Dataset,
		rules: Long,
	): String =
		when (run.status) {
			RunStatus.QUEUED -> text(if (dataset.status == DatasetStatus.READY) "result.waiting" else "result.waiting-for-file")
			RunStatus.RUNNING -> text(if (run.round == 0) "result.reading" else "result.finding")
			RunStatus.SUCCEEDED -> text("result.done.${if (rules == 0L) run.mode.code() else "rules"}", listOf(rules))
			RunStatus.FAILED -> text("result.failed.${run.errorCode}")
			RunStatus.CANCELLED -> if (run.errorCode == null) text("result.stopped") else state(dataset)
		}

	/**
	 * What is wrong with a file. Numbers come as text, but for the plural they must be numbers. Of repeated names a few are
	 * enough, with their [count] in all.
	 */
	fun problem(
		code: String,
		args: List<String>,
		count: Int = args.size,
	): String =
		text(
			"file.problem.$code",
			when (code) {
				REPEATED -> {
					listOf(some(args.map(::columnName), count), count)
				}

				UNNAMED -> {
					val all = args.firstOrNull()?.toIntOrNull()
					requireNotNull(all) { "how many columns?" }
					listOf(some(args.drop(1), all), all)
				}

				else -> {
					args.map { it.toLongOrNull() ?: it }
				}
			},
		)

	private fun columnName(name: String): String {
		val shown = Excerpt.of(name, NAME_LETTERS).text
		return if (name.isEmpty()) text("file.unnamed-column") else text("file.problem.name", listOf(shown))
	}

	/** The first few of [items], and how many of [count] are left. */
	private fun some(
		items: List<String>,
		count: Int,
	): String {
		require(count >= items.size) { "$count is less than ${items.size}" }
		val named = items.take(NAMED).joinToString()
		val others = count - minOf(items.size, NAMED)
		return if (others == 0) named else text("file.and-more", listOf(named, others))
	}

	private fun key(choice: Enum<*>): String =
		when (choice) {
			is Mode -> "mode.${choice.code()}"
			is Heuristic -> "heuristic.${choice.code()}"
			is LegacyFormat -> "format.${choice.code}"
			else -> error("no texts for $choice")
		}

	private fun text(
		key: String,
		args: List<Any> = emptyList(),
	): String = messages.getMessage(key, args.toTypedArray(), Language.current().locale)

	private companion object {
		/** The problem whose arguments are column names. */
		const val REPEATED = "duplicate-column-names"

		/** The problem whose arguments are a number of columns and the positions of the first. */
		const val UNNAMED = "unnamed-columns"

		/** So many columns a sentence names. */
		const val NAMED = 3
		const val NAME_LETTERS = 100
	}
}
