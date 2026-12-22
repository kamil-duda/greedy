package org.kduda.greedy.testing.golden

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import java.nio.file.Files
import java.nio.file.Path

/** `manifest.json` as a tree, written back as legacy wrote it: Jackson's default pretty printer, no final newline. */
internal object GoldenManifest {
	private val mapper = ObjectMapper()

	fun read(path: Path): ObjectNode = mapper.readTree(path.toFile()) as ObjectNode

	fun render(manifest: ObjectNode): String = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(manifest)

	fun write(
		path: Path,
		manifest: ObjectNode,
	) {
		Files.writeString(path, render(manifest))
	}

	/** Changes the node of [case] in the manifest at [path] with [edit], then adds [registry] to its `registry` once. */
	fun change(
		path: Path,
		case: GoldenCase,
		registry: Int,
		edit: (ObjectNode) -> Unit,
	) {
		val manifest = read(path)
		val node =
			manifest.get("cases").map { it as ObjectNode }.single {
				it.get("input").asText() == case.input && it.get("mode").asText() == case.mode &&
					it.get("heuristic").asText() == case.heuristic
			}
		edit(node)
		val numbers = node.get("registry") as? ArrayNode ?: node.putArray("registry")
		if (numbers.none { it.asInt() == registry }) numbers.add(registry)
		write(path, manifest)
	}
}
