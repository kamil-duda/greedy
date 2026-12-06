package org.kduda.greedy.app.export

/** Writes rules in the legacy formats, byte for byte as the legacy app did. */
object LegacyFormats {
	/** Writes [rules] to [out] in [format], in the order given. */
	@Suppress("UnusedParameter") // a stub until Phase 4
	fun write(
		format: LegacyFormat,
		rules: Sequence<Rule>,
		out: Appendable,
	): Unit = TODO("Phase 4")
}
