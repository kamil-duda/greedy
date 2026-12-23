package org.kduda.greedy.app.web

import org.kduda.greedy.app.accounts.AccountProblem
import org.kduda.greedy.app.domain.LimitReached
import org.springframework.context.MessageSource
import org.springframework.stereotype.Component
import java.util.Locale

/** The sentences of `messages.properties` for what the app has codes for. */
@Component
class Texts(
	private val messages: MessageSource,
) {
	fun of(problem: AccountProblem): String = text("account.${problem.code}", problem.args)

	fun of(refusal: LimitReached): String =
		text("limit.${refusal.limit.name.lowercase().replace('_', '-')}", listOf(refusal.maximum))

	private fun text(
		key: String,
		args: List<String> = emptyList(),
	): String = messages.getMessage(key, args.toTypedArray(), Locale.ENGLISH)
}
