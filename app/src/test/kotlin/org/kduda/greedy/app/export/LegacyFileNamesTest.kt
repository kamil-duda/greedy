package org.kduda.greedy.app.export

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.testing.Pending

/**
 * Content types of the legacy formats, and the legacy download names, ported from the legacy `ExplorationServiceTest`.
 */
class LegacyFileNamesTest {
	@Test
	fun `csv files are text-csv and rses files text-plain`() {
		LegacyFormat.CSV.contentType shouldBe "text/csv"
		LegacyFormat.CSV_WITH_METADATA.contentType shouldBe "text/csv"
		LegacyFormat.RSES.contentType shouldBe "text/plain"
	}

	// The upload name is cut at its first dot (registry #5 changes that in Phase 4)
	@ParameterizedTest(name = "{0} {1} {2} {3} -> {4}")
	@CsvSource(
		"my.data.v2.csv, DECISION_TABLE,     M,       CSV,               my-dt-rules-m.csv",
		"paper.csv,      INFORMATION_SYSTEM, MAX_COV, RSES,              paper-is-rules-maxCov.rul",
		"paper.csv,      DECISION_TABLE,     POLY,    CSV_WITH_METADATA, paper-dt-rules-poly-wmetadata.csv",
		"data,           DECISION_TABLE,     M,       CSV,               data-dt-rules-m.csv",
		".hidden.csv,    DECISION_TABLE,     M,       CSV,               -dt-rules-m.csv",
	)
	@Pending("Phase 4")
	fun `the file name is the upload name up to its first dot, the mode, the heuristic and the format suffix`(
		uploadName: String,
		mode: Mode,
		heuristic: Heuristic,
		format: LegacyFormat,
		expected: String,
	) {
		format.fileName(uploadName, mode, heuristic) shouldBe expected
	}
}
