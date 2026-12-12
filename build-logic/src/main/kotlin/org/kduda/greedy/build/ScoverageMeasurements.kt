package org.kduda.greedy.build

import java.io.File

/**
 * The measurement files that instrumented code writes into the scoverage plugin's data directory (one per thread of a
 * test JVM, named [PREFIX]…), and the copy of them that `test` keeps as its own output, so that a `test` taken from the
 * build cache brings its measurements back (`greedy.scala.gradle.kts`).
 *
 * [PLACEHOLDER] is an empty measurement file. The plugin reruns `test`, and never takes it from the cache, while the
 * data directory holds no measurement file at all; the placeholder is never cleared, saved or restored.
 */
object ScoverageMeasurements {
	const val PREFIX = "scoverage.measurements."
	const val PLACEHOLDER = "${PREFIX}placeholder"

	/** Deletes the measurements in [dataDir], all but the placeholder. */
	fun clear(dataDir: File) {
		measurements(dataDir).forEach { it.delete() }
	}

	/** Leaves [target] holding a copy of the measurements in [dataDir] and nothing else. */
	fun save(
		dataDir: File,
		target: File,
	) {
		target.deleteRecursively()
		target.mkdirs()
		measurements(dataDir).forEach { it.copyTo(target.resolve(it.name)) }
	}

	/** Replaces the measurements in [dataDir] with those saved in [saved] (none if it does not exist). */
	fun restore(
		saved: File,
		dataDir: File,
	) {
		clear(dataDir)
		measurements(saved).forEach { it.copyTo(dataDir.resolve(it.name)) }
	}

	private fun measurements(dir: File): List<File> =
		dir.listFiles { _, name -> name.startsWith(PREFIX) && name != PLACEHOLDER }?.toList().orEmpty()
}
