package org.kduda.greedy.build

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ScoverageMeasurementsTest {
	@TempDir
	lateinit var root: File

	private val dataDir by lazy { root.resolve("scoverage").apply { mkdirs() } }

	@Test
	fun `clear deletes the measurements and keeps the compiler's data and the placeholder`() {
		write(dataDir, "scoverage.coverage", "statements")
		write(dataDir, ScoverageMeasurements.PLACEHOLDER, "")
		write(dataDir, "scoverage.measurements.a1.1", "1\n2\n")

		ScoverageMeasurements.clear(dataDir)

		assertEquals(setOf("scoverage.coverage", ScoverageMeasurements.PLACEHOLDER), names(dataDir))
	}

	@Test
	fun `save leaves the target with exactly the measurements, without the placeholder`() {
		write(dataDir, "scoverage.coverage", "statements")
		write(dataDir, ScoverageMeasurements.PLACEHOLDER, "")
		write(dataDir, "scoverage.measurements.a1.1", "1\n")
		write(dataDir, "scoverage.measurements.a1.2", "2\n")
		val saved = root.resolve("saved")
		write(saved, "scoverage.measurements.old.1", "9\n")

		ScoverageMeasurements.save(dataDir, saved)

		assertEquals(setOf("scoverage.measurements.a1.1", "scoverage.measurements.a1.2"), names(saved))
		assertEquals("2\n", saved.resolve("scoverage.measurements.a1.2").readText())
	}

	@Test
	fun `restore puts the saved measurements in place of those in the data directory`() {
		write(dataDir, "scoverage.coverage", "statements")
		write(dataDir, ScoverageMeasurements.PLACEHOLDER, "")
		write(dataDir, "scoverage.measurements.other-run.1", "7\n")
		val saved = root.resolve("saved")
		write(saved, "scoverage.measurements.a1.1", "1\n")

		ScoverageMeasurements.restore(saved, dataDir)

		assertEquals(
			setOf("scoverage.coverage", ScoverageMeasurements.PLACEHOLDER, "scoverage.measurements.a1.1"),
			names(dataDir),
		)
		assertEquals("1\n", dataDir.resolve("scoverage.measurements.a1.1").readText())
	}

	@Test
	fun `restore from a missing copy leaves no measurements`() {
		write(dataDir, "scoverage.measurements.other-run.1", "7\n")

		ScoverageMeasurements.restore(root.resolve("never-written"), dataDir)

		assertEquals(emptySet<String>(), names(dataDir))
	}

	private fun write(
		dir: File,
		name: String,
		text: String,
	) {
		dir.mkdirs()
		dir.resolve(name).writeText(text)
	}

	private fun names(dir: File): Set<String> = dir.list().orEmpty().toSet()
}
