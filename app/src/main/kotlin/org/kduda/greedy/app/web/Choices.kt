package org.kduda.greedy.app.web

import org.kduda.greedy.app.export.LegacyFormat
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException

/** One of several options, with its explanation. */
class Choice(
	val code: String,
	val name: String,
	val explanation: String,
	val isDefault: Boolean,
)

/** What users choose from. A form or an address names a choice by its code; any other code is a bad request. */
@Component
class Choices(
	private val texts: Texts,
) {
	fun modes(): List<Choice> = Mode.entries.map { choice(it, it.code(), Mode.DECISION_TABLE) }

	fun heuristics(): List<Choice> = Heuristic.entries.map { choice(it, it.code(), Heuristic.M) }

	fun formats(): List<Choice> = LegacyFormat.entries.map { choice(it, it.code, LegacyFormat.CSV) }

	fun mode(code: String): Mode = Mode.entries.firstOrNull { it.code() == code } ?: throw unknown()

	fun heuristic(code: String): Heuristic = Heuristic.entries.firstOrNull { it.code() == code } ?: throw unknown()

	fun format(code: String): LegacyFormat = LegacyFormat.entries.firstOrNull { it.code == code } ?: throw unknown()

	private fun choice(
		option: Enum<*>,
		code: String,
		default: Enum<*>,
	) = Choice(code, texts.name(option), texts.explanation(option), isDefault = option == default)

	private fun unknown() = ResponseStatusException(HttpStatus.BAD_REQUEST)
}
