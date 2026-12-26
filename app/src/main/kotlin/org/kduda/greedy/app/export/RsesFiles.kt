package org.kduda.greedy.app.export

import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.runs.Run
import java.io.OutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The rules that [run] found in [dataset], as files for RSES: one, or an archive with one per decided column. */
internal class RsesFiles(
	private val dataset: Dataset,
	private val run: Run,
) {
	private val columns = checkNotNull(dataset.columns)
	private val attributes = columns.mapIndexed { place, name -> RsesAttribute(name, dataset.columnDigits?.get(place)) }
	private val name = "${RuleFormat.baseName(dataset.name)}, ${run.mode.code()}, ${run.heuristic.code()}"

	/** The letters of the files. RSES reads the ISO ones only. Of a file read in before they were kept nothing is known. */
	val charset: Charset = dataset.charset ?: Charsets.UTF_8

	/** Writes the one rule set that [read] gives, or one without rules for the last column when it gives none. */
	fun writeOne(
		out: OutputStream,
		read: ((RuleSet) -> Unit) -> Unit,
	) {
		var isWritten = false
		read { rules ->
			write(name, rules, out)
			isWritten = true
		}
		if (!isWritten) write(name, RuleList(columns.lastIndex, emptyList()), out)
	}

	/** Writes every rule set that [read] gives as a file of a zip archive, and leaves [out] open. */
	fun writeAll(
		out: OutputStream,
		read: ((RuleSet) -> Unit) -> Unit,
	) {
		val zip = ZipOutputStream(out)
		read { rules ->
			// a time that does not change, so that the same rules always give the same archive
			zip.putNextEntry(ZipEntry(fileName(rules.column)).apply { time = run.createdAt.toEpochMilli() })
			write("$name, ${columns[rules.column]}", rules, zip)
			zip.closeEntry()
		}
		zip.finish()
	}

	private fun write(
		name: String,
		rules: RuleSet,
		out: OutputStream,
	) {
		val writer = out.bufferedWriter(charset)
		RsesRuleSet.write(name, attributes, rules, writer)
		writer.flush()
	}

	/** The number of the column, which tells files apart whose names are cut or changed alike, and its name. */
	private fun fileName(column: Int): String {
		val number = "${column + 1}".padStart("${columns.size}".length, '0')
		val name = DownloadNames.safe(columns[column]).replace(UNSAFE, "_")
		// not in the middle of a character that takes two places
		val cut = name.take(LONGEST).dropLastWhile { it.isHighSurrogate() }
		return if (cut.isEmpty()) "$number.rul" else "$number-$cut.rul"
	}

	private companion object {
		/** What Windows does not have in file names, besides what no download has. */
		val UNSAFE = Regex("[:*?<>|]")
		const val LONGEST = 60
	}
}
