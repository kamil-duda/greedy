package org.kduda.greedy.app.export

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode

/**
 * Content types, and the legacy download names, ported from the legacy `ExplorationServiceTest`.
 */
class RuleFormatTest {
	@Test
	fun `csv files are text-csv and rses files text-plain, or an archive for every column`() {
		for (mode in Mode.entries) {
			RuleFormat.CSV.contentType(mode) shouldBe "text/csv"
			RuleFormat.CSV_WITH_METADATA.contentType(mode) shouldBe "text/csv"
			RuleFormat.RSES_RULES_ONLY.contentType(mode) shouldBe "text/plain"
		}
		RuleFormat.RSES.contentType(Mode.DECISION_TABLE) shouldBe "text/plain"
		RuleFormat.RSES.contentType(Mode.INFORMATION_SYSTEM) shouldBe "application/zip"
	}

	@ParameterizedTest(name = "{0} {1} {2} {3} -> {4}")
	@CsvSource(
		"my.data.v2.csv, DECISION_TABLE,     M,       CSV,               my.data.v2-dt-rules-m.csv",
		"paper.csv,      INFORMATION_SYSTEM, MAX_COV, RSES_RULES_ONLY,   paper-is-rules-maxCov-rules-only.rul",
		"paper.csv,      DECISION_TABLE,     POLY,    CSV_WITH_METADATA, paper-dt-rules-poly-wmetadata.csv",
		"data,           DECISION_TABLE,     M,       CSV,               data-dt-rules-m.csv",
		".hidden.csv,    DECISION_TABLE,     M,       CSV,               .hidden-dt-rules-m.csv",
		".hidden,        DECISION_TABLE,     M,       CSV,               .hidden-dt-rules-m.csv",
		"paper.csv,      DECISION_TABLE,     M,       RSES,              paper-dt-rules-m.rul",
		"paper.csv,      DECISION_TABLE,     M,       RSES_RULES_ONLY,   paper-dt-rules-m-rules-only.rul",
		"paper.csv,      INFORMATION_SYSTEM, LOG,     RSES,              paper-is-rules-log.zip",
		"archive.tar.gz, INFORMATION_SYSTEM, MAX_COV, RSES_RULES_ONLY,   archive.tar-is-rules-maxCov-rules-only.rul",
	)
	fun `the file name is the upload name without its extension, mode, heuristic and format suffix (registry 5)`(
		uploadName: String,
		mode: Mode,
		heuristic: Heuristic,
		format: RuleFormat,
		expected: String,
	) {
		format.fileName(uploadName, mode, heuristic) shouldBe expected
	}
}
