package org.kduda.greedy.app.export

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode

/** The rule-file formats of the legacy app: their code in forms, the end of their file name and their content type. */
enum class LegacyFormat(
	val code: String,
	val suffix: String,
	val contentType: String,
) {
	CSV("csv", ".csv", "text/csv"),
	CSV_WITH_METADATA("csvm", "-wmetadata.csv", "text/csv"),
	RSES("rses", ".rul", "text/plain"),
	;

	/**
	 * `<upload name without its extension>-<mode>-rules-<heuristic><suffix>`, made safe as a file name. A dot at the start
	 * does not begin an extension.
	 */
	fun fileName(
		uploadName: String,
		mode: Mode,
		heuristic: Heuristic,
	): String {
		val dot = uploadName.lastIndexOf('.')
		val baseName = if (dot > 0) uploadName.substring(0, dot) else uploadName
		return DownloadNames.safe("$baseName-${mode.code()}-rules-${heuristic.code()}$suffix")
	}
}
