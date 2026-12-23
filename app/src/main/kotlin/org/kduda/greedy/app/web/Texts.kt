package org.kduda.greedy.app.web

import org.kduda.greedy.app.accounts.AccountProblem
import org.springframework.context.MessageSource
import org.springframework.stereotype.Component
import java.util.Locale

/** The sentences of `messages.properties` for what the app has codes for. */
@Component
class Texts(
	private val messages: MessageSource,
) {
	fun of(problem: AccountProblem): String = text("account.${problem.code}", problem.args)

	private fun text(
		key: String,
		args: List<String> = emptyList(),
	): String = messages.getMessage(key, args.toTypedArray(), Locale.ENGLISH)
}
