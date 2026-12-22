package org.kduda.greedy.testing.golden

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import java.nio.file.Files
import java.nio.file.Path

/** An input and the way it is read: `dt` (decision table) or `is` (information system). */
data class InputMode(
	val input: String,
	val mode: String,
)

/**
 * One manifest entry: the outputs of an input in a mode with a heuristic, the exception that stopped legacy, or the
 * upload problem that rejects the input now.
 */
data class GoldenCase(
	val input: String,
	val mode: String,
	val heuristic: String,
	val outputs: Map<String, String>,
	val error: String?,
	val formatErrors: Map<String, String>,
	/** The registry changes that rewrote this case's outputs since the legacy run, in the order applied. */
	val registry: List<Int> = emptyList(),
	/** The code of the upload problem that rejects this input (manifest key `rejected`), or null. */
	val rejected: String? = null,
) {
	val id = "$input $mode $heuristic"
}

/**
 * The committed golden corpus (`golden/`): inputs, outputs and the manifest. Outputs are legacy's, except where a
 * registry change rewrote them through [update].
 */
class GoldenCorpus(
	val root: Path,
) {
	private val mapper = ObjectMapper()

	fun cases(): List<GoldenCase> =
		readTree("outputs/manifest.json").get("cases").map { node ->
			GoldenCase(
				input = node.get("input").asText(),
				mode = node.get("mode").asText(),
				heuristic = node.get("heuristic").asText(),
				outputs = stringMap(node.get("outputs")),
				error = node.get("error")?.takeUnless { it.isNull }?.asText(),
				formatErrors = stringMap(node.get("formatErrors")),
				registry = node.get("registry")?.map { it.asInt() } ?: emptyList(),
				rejected = node.get("rejected")?.takeUnless { it.isNull }?.asText(),
			)
		}

	/** Input modes whose legacy output depends on a most-common-decision tie (`mcd-ties.json`). */
	fun mcdTies(): Set<InputMode> = inputModes(readTree("outputs/mcd-ties.json").get("inputModes"))

	/** Input modes with a case that differed between the two golden runs (`nondeterministic.json`). */
	fun nondeterministicInputModes(): Set<InputMode> = inputModes(readTree("outputs/nondeterministic.json").get("cases"))

	fun input(id: String): Path = root.resolve("inputs").resolve("$id.csv")

	/** The output file of a case in a format (`csv`, `rses`, `csvm`), or null when the manifest lists none. */
	fun output(
		case: GoldenCase,
		format: String,
	): Path? = case.outputs[format]?.let { root.resolve("outputs").resolve(case.input).resolve(it) }

	/**
	 * Replaces the outputs of [case] with [rules] in every format and records registry change [registry] in its manifest
	 * node: files `<mode>-<heuristic>.rul`, `.csv` and `-wmetadata.csv` (UTF-8, `\n`), `outputs` the formats written,
	 * `error` null, `formatErrors` legacy's csvm failure for no rules (and no csvm file), otherwise empty, and the number
	 * added to `registry` once. Every other byte of the manifest stays as it was.
	 */
	fun update(
		case: GoldenCase,
		rules: List<LegacyRule>,
		registry: Int,
	) {
		val directory = Files.createDirectories(root.resolve("outputs").resolve(case.input))
		val base = "${case.mode}-${case.heuristic}"
		val outputs = linkedMapOf("csv" to "$base.csv", "rses" to "$base.rul")
		Files.writeString(directory.resolve(outputs.getValue("csv")), LegacyOutputs.csv(rules))
		Files.writeString(directory.resolve(outputs.getValue("rses")), LegacyOutputs.rses(rules))
		val csvm = directory.resolve("$base-wmetadata.csv")
		val formatErrors =
			if (rules.isEmpty()) {
				Files.deleteIfExists(csvm)
				mapOf("csvm" to UnsupportedOperationException::class.java.name)
			} else {
				Files.writeString(csvm, LegacyOutputs.csvWithMetadata(rules))
				outputs["csvm"] = csvm.fileName.toString()
				emptyMap()
			}

		GoldenManifest.change(root.resolve("outputs/manifest.json"), case, registry) { node ->
			node.replace("outputs", mapper.valueToTree(outputs))
			node.putNull("error")
			node.replace("formatErrors", mapper.valueToTree(formatErrors))
		}
	}

	/**
	 * Records that registry change [registry] rejects the input of [case] at upload with problem [code]: its output
	 * files are deleted, and its manifest node gets `outputs` and `formatErrors` empty, `error` null, `rejected` the code
	 * and the number added to `registry` once. Every other byte of the manifest stays as it was.
	 */
	fun reject(
		case: GoldenCase,
		code: String,
		registry: Int,
	) {
		val directory = root.resolve("outputs").resolve(case.input)
		val base = "${case.mode}-${case.heuristic}"
		listOf("$base.csv", "$base.rul", "$base-wmetadata.csv").forEach { Files.deleteIfExists(directory.resolve(it)) }
		GoldenManifest.change(root.resolve("outputs/manifest.json"), case, registry) { node ->
			node.replace("outputs", mapper.createObjectNode())
			node.putNull("error")
			node.replace("formatErrors", mapper.createObjectNode())
			node.put("rejected", code)
		}
	}

	private fun readTree(relative: String): JsonNode = mapper.readTree(root.resolve(relative).toFile())

	private fun inputModes(nodes: JsonNode): Set<InputMode> =
		nodes.map { InputMode(it.get("input").asText(), it.get("mode").asText()) }.toSet()

	private fun stringMap(node: JsonNode?): Map<String, String> =
		if (node == null || node.isNull) {
			emptyMap()
		} else {
			node.properties().associate { it.key to it.value.asText() }
		}

	companion object {
		/**
		 * Inputs whose goldens reflect legacy CSV reading, which the new upload path replaces, by registry number. Phase 4
		 * updates their goldens and removes the entries.
		 */
		val KNOWN_DIFFERENCES: Map<String, Int> =
			mapOf("edge/bom-crlf" to 13, "edge/quoted-values" to 14, "edge/duplicate-names" to 11)

		fun fromSystemProperties(): GoldenCorpus {
			val repoRoot = checkNotNull(System.getProperty("greedy.repo.root")) { "system property greedy.repo.root is not set" }
			return GoldenCorpus(Path.of(repoRoot).resolve("golden"))
		}
	}
}
