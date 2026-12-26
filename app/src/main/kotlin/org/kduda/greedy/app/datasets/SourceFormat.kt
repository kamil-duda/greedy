package org.kduda.greedy.app.datasets

/** What an uploaded file is written as. */
enum class SourceFormat {
	CSV,

	/** A data file of RSES. */
	TAB,
	;

	/** As `datasets.source_format` has it. */
	val code: String = name.lowercase()

	companion object {
		/** By the end of the file's name, all that a browser knows of a `.tab`. */
		fun of(fileName: String): SourceFormat = if (fileName.endsWith(".tab", ignoreCase = true)) TAB else CSV
	}
}
