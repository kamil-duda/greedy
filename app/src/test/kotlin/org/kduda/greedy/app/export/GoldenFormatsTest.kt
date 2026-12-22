package org.kduda.greedy.app.export

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.golden.GoldenRules
import org.kduda.greedy.testing.golden.GoldenCase
import org.kduda.greedy.testing.golden.GoldenCorpus
import org.kduda.greedy.testing.golden.GoldenFiles
import java.nio.file.Files

/**
 * The golden corpus against [LegacyFormats]: for every case legacy completed, the rules of its golden `.rul` file are
 * written again in every format the manifest lists, and each must equal the golden file order-insensitively
 * (`GoldenFiles.normalize`); a format legacy failed on (`formatErrors`) must fail. Also run by `make golden`.
 */
class GoldenFormatsTest {
	private val corpus = GoldenCorpus.fromSystemProperties()

	@Test
	fun `every golden output is written again from the rules of its rul file`() {
		// Rejected inputs never reach rule induction, so they have no outputs to write
		val cases = corpus.cases().filter { it.error == null && it.rejected == null }
		val mismatches = cases.flatMap(::mismatches)

		withClue(
			"${mismatches.size} mismatches in ${cases.size} cases; the first $SHOWN:\n" +
				mismatches.take(SHOWN).joinToString("\n"),
		) {
			mismatches.size shouldBe 0
		}
	}

	private fun mismatches(case: GoldenCase): List<String> {
		val rules = GoldenRules.of(corpus, case)
		val written =
			case.outputs.mapNotNull { (code, fileName) ->
				val golden = Files.readString(checkNotNull(corpus.output(case, code)))
				write(GoldenRules.format(code), rules).fold(
					onSuccess = {
						"${case.id} $code: differs from $fileName".takeIf { _ ->
							GoldenFiles.normalize(fileName, it) != GoldenFiles.normalize(fileName, golden)
						}
					},
					onFailure = { "${case.id} $code: throws $it" },
				)
			}
		val failing =
			case.formatErrors.mapNotNull { (code, legacyError) ->
				"${case.id} $code: legacy threw $legacyError, this writes without error"
					.takeIf { write(GoldenRules.format(code), rules).isSuccess }
			}
		return written + failing
	}

	private fun write(
		format: LegacyFormat,
		rules: List<Rule>,
	): Result<String> =
		runCatching { StringBuilder().also { LegacyFormats.write(format, rules.asSequence(), it) }.toString() }

	private companion object {
		const val SHOWN = 20
	}
}
