package org.kduda.greedy.testing.golden

import com.fasterxml.jackson.databind.ObjectMapper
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
}
