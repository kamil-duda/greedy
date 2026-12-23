package org.kduda.greedy.app.web

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe

/** The words of the code that no user should read: people upload files and get rules. */
object InternalWords {
	private val WORDS =
		Regex(
			"""(?U)\b(spark|jobs?|runs?|datasets?|queues?|tables?|databases?|exception|null|""" +
				"""zadani\w*|zadań|kolejk\w*|kolejek|zbi[oó]r\w* danych|tabel\w*|baz\w* danych|wyjąt\w*)\b""",
			RegexOption.IGNORE_CASE,
		)

	/** What is in the tags of a page is for the browser. */
	private val TAGS = Regex("<[^>]*>")

	fun shouldNotBeIn(text: String) =
		withClue(text) { WORDS.findAll(text.replace(TAGS, " ")).map { it.value }.toList() shouldBe emptyList() }
}
