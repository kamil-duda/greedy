package org.kduda.greedy.app.export

/** The rules cannot be written in the format asked for: csv with metadata needs at least one rule. */
class FormatUnavailable(
	val format: LegacyFormat,
) : RuntimeException("no rules to write as $format")
