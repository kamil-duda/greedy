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

	/** `<upload name up to its first dot>-<mode>-rules-<heuristic><suffix>`, made safe as a file name. */
	fun fileName(
		uploadName: String,
		mode: Mode,
		heuristic: Heuristic,
	): String = DownloadNames.safe("${uploadName.substringBefore('.')}-${mode.code()}-rules-${heuristic.code()}$suffix")
}
