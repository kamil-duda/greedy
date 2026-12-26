package org.kduda.greedy.app.export

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode

/** The formats rules are saved in: their code in addresses, the end of their file name and their content type. */
enum class RuleFormat(
	val code: String,
	private val suffix: String,
	private val contentType: String,
) {
	CSV("csv", ".csv", "text/csv"),
	CSV_WITH_METADATA("csvm", "-wmetadata.csv", "text/csv"),

	/** Rule sets for RSES ([RsesRuleSet]). One decides one column, so the rules for every column are an archive. */
	RSES("rul", ".rul", "text/plain"),

	/**
	 * The lines with the rules alone, as the legacy app saved them. RSES reads only a complete rule set, so this file has
	 * a name of its own.
	 */
	RSES_RULES_ONLY("rses", "-rules-only.rul", "text/plain"),
	;

	fun isArchive(mode: Mode): Boolean = this == RSES && mode == Mode.INFORMATION_SYSTEM

	fun contentType(mode: Mode): String = if (isArchive(mode)) "application/zip" else contentType

	/**
	 * `<upload name without its extension>-<mode>-rules-<heuristic><suffix>`, made safe as a file name. A dot at the start
	 * does not begin an extension.
	 */
	fun fileName(
		uploadName: String,
		mode: Mode,
		heuristic: Heuristic,
	): String {
		val end = if (isArchive(mode)) ".zip" else suffix
		return DownloadNames.safe("${baseName(uploadName)}-${mode.code()}-rules-${heuristic.code()}$end")
	}

	companion object {
		fun baseName(uploadName: String): String {
			val dot = uploadName.lastIndexOf('.')
			return if (dot > 0) uploadName.substring(0, dot) else uploadName
		}
	}
}
