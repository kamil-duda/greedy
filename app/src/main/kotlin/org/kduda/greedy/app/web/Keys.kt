package org.kduda.greedy.app.web

import org.kduda.greedy.app.domain.NotFound
import java.util.UUID

/** The random keys that stand for files and results in addresses. */
object Keys {
	/** @throws NotFound when [text] is no key at all: whoever guesses learns nothing from the difference */
	fun parse(text: String): UUID =
		try {
			UUID.fromString(text)
		} catch (_: IllegalArgumentException) {
			throw NotFound()
		}
}
