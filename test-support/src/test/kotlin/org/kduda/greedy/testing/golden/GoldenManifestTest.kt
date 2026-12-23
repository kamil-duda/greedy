package org.kduda.greedy.testing.golden

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText

class GoldenManifestTest {
	private val corpus = GoldenCorpus.fromSystemProperties()
	private val manifest = corpus.root.resolve("outputs/manifest.json")
	private val mapper = ObjectMapper()

	@TempDir
	lateinit var temp: Path

	@Test
	fun `the manifest is written back byte for byte`() {
		GoldenManifest.render(GoldenManifest.read(manifest)) shouldBe manifest.readText()
	}

	@Test
	fun `a case's registry list is read as written, absent meaning empty, and names only changes that rewrite goldens`() {
		val nodes = mapper.readTree(manifest.toFile()).get("cases").toList()
		val cases = corpus.cases()

		cases.map { it.registry } shouldBe nodes.map { node -> node.get("registry")?.map { it.asInt() } ?: emptyList() }
		(cases.flatMap { it.registry }.toSet() - setOf(2, 3, 6, 10, 11, 12, 13, 14, 15)) shouldBe emptySet()
	}

	@Test
	fun `a case's rejection is read as written, absent meaning none`() {
		val nodes = mapper.readTree(manifest.toFile()).get("cases").toList()

		corpus.cases().map { it.rejected } shouldBe nodes.map { it.get("rejected")?.asText() }
	}

	@Test
	fun `reject removes a case's outputs and records the rejection and the registry change`() {
		val copy = copyOf("edge/single-decision")
		val case = copy.case("edge/single-decision dt m")
		val dir = copy.root.resolve("outputs/edge/single-decision")

		copy.reject(case, "header-only", 15)

		dir.resolve("dt-m.rul").exists() shouldBe false
		dir.resolve("dt-m.csv").exists() shouldBe false
		dir.resolve("is-m.rul").exists() shouldBe true
		copy.case(case.id) shouldBe
			case.copy(outputs = emptyMap(), formatErrors = emptyMap(), registry = listOf(15), rejected = "header-only")
		copy.manifestText() shouldBe
			expectedManifest(case.id) { node ->
				node.replace("outputs", mapper.createObjectNode())
				node.putNull("error")
				node.replace("formatErrors", mapper.createObjectNode())
				node.put("rejected", "header-only")
				node.putArray("registry").add(15)
			}
	}

	@Test
	fun `reject turns a failed case into a rejection, once`() {
		val copy = copyOf("edge/empty-file")
		val case = copy.failed("edge/empty-file is log")

		copy.reject(case, "empty-file", 15)
		copy.reject(copy.case(case.id), "empty-file", 15)

		copy.case(case.id) shouldBe case.copy(error = null, registry = listOf(15), rejected = "empty-file")
		copy.manifestText() shouldBe
			expectedManifest(case.id) { node ->
				node.replace("outputs", mapper.createObjectNode())
				node.putNull("error")
				node.replace("formatErrors", mapper.createObjectNode())
				node.put("rejected", "empty-file")
				node.putArray("registry").add(15)
			}
	}

	@Test
	fun `update writes the outputs of a rule set that legacy left empty`() {
		val copy = copyOf("edge/single-decision")
		val case = copy.case("edge/single-decision dt m")
		val rule = LegacyRule(listOf(LegacyCondition("a", "1")), "d", "y", 1)

		copy.update(case, listOf(rule), 2)

		val dir = copy.root.resolve("outputs/edge/single-decision")
		dir.resolve("dt-m.rul").readText() shouldBe "(a=1)=>(d=y[1]) 1\n"
		dir.resolve("dt-m.csv").readText() shouldBe "0,(a = 1) -> y,1\n"
		dir.resolve("dt-m-wmetadata.csv").readText() shouldBe LegacyOutputs.csvWithMetadata(listOf(rule))
		copy.case("edge/single-decision dt m") shouldBe
			case.copy(
				outputs = mapOf("csv" to "dt-m.csv", "rses" to "dt-m.rul", "csvm" to "dt-m-wmetadata.csv"),
				formatErrors = emptyMap(),
				registry = listOf(2),
			)
		copy.manifestText() shouldBe
			expectedManifest(case.id) { node ->
				node.replace("outputs", mapper.readTree("""{"csv":"dt-m.csv","rses":"dt-m.rul","csvm":"dt-m-wmetadata.csv"}"""))
				node.replace("formatErrors", mapper.createObjectNode())
				node.putArray("registry").add(2)
			}
	}

	@Test
	fun `update of an empty rule set writes empty rses and csv and removes csv with metadata`() {
		val copy = copyOf("public/lenses")
		val case = copy.case("public/lenses dt m")
		val dir = copy.root.resolve("outputs/public/lenses")
		dir.resolve("dt-m-wmetadata.csv").exists() shouldBe true

		copy.update(case, emptyList(), 10)

		dir.resolve("dt-m.rul").readText() shouldBe ""
		dir.resolve("dt-m.csv").readText() shouldBe ""
		dir.resolve("dt-m-wmetadata.csv").exists() shouldBe false
		copy.manifestText() shouldBe
			expectedManifest(case.id) { node ->
				node.replace("outputs", mapper.readTree("""{"csv":"dt-m.csv","rses":"dt-m.rul"}"""))
				node.replace("formatErrors", mapper.readTree("""{"csvm":"java.lang.UnsupportedOperationException"}"""))
				node.withArrayProperty("registry").add(10)
			}
	}

	@Test
	fun `update turns a failed case into outputs and adds each registry number once`() {
		val copy = copyOf("edge/dotted-names")
		val case = copy.failed("edge/dotted-names dt m")
		val rule = LegacyRule(listOf(LegacyCondition("c", "null")), "d", "y", 2)

		copy.update(case, listOf(rule), 10)
		copy.update(copy.case(case.id), listOf(rule), 10)
		copy.update(copy.case(case.id), listOf(rule), 12)

		copy.root.resolve("outputs/edge/dotted-names/dt-m.rul").readText() shouldBe "(c=null)=>(d=y[2]) 2\n"
		copy.manifestText() shouldBe
			expectedManifest(case.id) { node ->
				node.replace("outputs", mapper.readTree("""{"csv":"dt-m.csv","rses":"dt-m.rul","csvm":"dt-m-wmetadata.csv"}"""))
				node.putNull("error")
				node.putArray("registry").add(10).add(12)
			}
	}

	/** A corpus in [temp] with the manifest and the outputs of [input]. */
	private fun copyOf(input: String): GoldenCorpus {
		val root = temp.resolve("golden")
		val outputs = root.resolve("outputs").createDirectories()
		manifest.copyTo(outputs.resolve("manifest.json"))
		val source = corpus.root.resolve("outputs").resolve(input)
		if (Files.isDirectory(source)) {
			val target = outputs.resolve(input).createDirectories()
			Files.list(source).use { files -> files.forEach { it.copyTo(target.resolve(it.fileName)) } }
		}
		return GoldenCorpus(root)
	}

	/** Case [id] as a legacy failure: no outputs, an exception, untouched by any registry change. */
	private fun GoldenCorpus.failed(id: String): GoldenCase {
		val path = root.resolve("outputs/manifest.json")
		val tree = GoldenManifest.read(path)
		val node = tree.node(id)
		node.putNull("outputs")
		node.put("error", "org.apache.spark.sql.AnalysisException")
		node.remove(listOf("rejected", "registry"))
		GoldenManifest.write(path, tree)
		return case(id)
	}

	private fun GoldenCorpus.case(id: String): GoldenCase = cases().single { it.id == id }

	private fun GoldenCorpus.manifestText(): String = root.resolve("outputs/manifest.json").readText()

	/** The committed manifest with the node of case [id] changed by [change]: no other byte may differ. */
	private fun expectedManifest(
		id: String,
		change: (ObjectNode) -> Unit,
	): String {
		val tree = GoldenManifest.read(manifest)
		change(tree.node(id))
		return GoldenManifest.render(tree)
	}

	private fun ObjectNode.node(id: String): ObjectNode =
		get("cases").map { it as ObjectNode }.single {
			"${it.get("input").asText()} ${it.get("mode").asText()} ${it.get("heuristic").asText()}" == id
		}
}
