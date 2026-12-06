package org.kduda.greedy.app.export

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode

/** The rule-file formats of the legacy app: the end of their file name and their content type. */
enum class LegacyFormat(
	val suffix: String,
	val contentType: String,
) {
	CSV(".csv", "text/csv"),
	CSV_WITH_METADATA("-wmetadata.csv", "text/csv"),
	RSES(".rul", "text/plain"),
	;

	/** The legacy download name: `<upload name up to its first dot>-<mode>-rules-<heuristic><suffix>`. */
	@Suppress("UnusedParameter") // a stub until Phase 4
	fun fileName(
		uploadName: String,
		mode: Mode,
		heuristic: Heuristic,
	): String = TODO("Phase 4")
}
