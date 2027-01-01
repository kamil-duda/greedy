package org.kduda.greedy.build

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class PinnedVersionsTest {
	private val catalog =
		Catalog.parse(
			"""
			# comment
			[versions]
			spring-boot = "4.1.2"
			kotlin = "2.3.21"
			scala = "2.13.18"
			mockk = "1.14.13"
			gone = "1.0"
			ktlint = "1.8.0"

			[libraries]
			boot-plugin = { module = "org.springframework.boot:spring-boot-gradle-plugin", version.ref = "spring-boot" }
			boot-bom = { module = "org.springframework.boot:spring-boot-dependencies", version.ref = "spring-boot" }
			boot-starter = { module = "org.springframework.boot:spring-boot-starter-webmvc" }
			kotlin-reflect = { module = "org.jetbrains.kotlin:kotlin-reflect", version.ref = "kotlin" }
			scala-library = { module = "org.scala-lang:scala-library", version.ref = "scala" }
			mockk = { module = "io.mockk:mockk", version.ref = "mockk" }
			gone = { module = "org.example:gone", version.ref = "gone" }
			""".trimIndent(),
		)

	private val report =
		UpdateReport.parse(
			"""
			{"current": {"dependencies": [
				{"group": "io.mockk", "name": "mockk", "version": "1.14.13"},
				{"group": "org.springframework.boot", "name": "spring-boot-gradle-plugin", "version": "4.1.2"}]},
			 "exceeded": {"dependencies": []},
			 "outdated": {"dependencies": [
				{"group": "org.springframework.boot", "name": "spring-boot-dependencies", "version": "4.1.2",
				 "available": {"milestone": "4.2.1", "patch": "4.1.4", "minor": "4.2.1"}},
				{"group": "org.jetbrains.kotlin", "name": "kotlin-reflect", "version": "2.3.21",
				 "available": {"milestone": "2.5.0", "patch": null, "minor": "2.5.0"}},
				{"group": "org.scala-lang", "name": "scala-library", "version": "2.13.18",
				 "available": {"milestone": "3.10.1", "patch": null, "minor": null}}]},
			 "unresolved": {"dependencies": [{"group": "org.example", "name": "gone", "version": "1.0"}]},
			 "gradle": {"running": {"version": "9.9.0"},
			            "current": {"version": "9.9.4", "isUpdateAvailable": true, "isFailure": false}}}
			""".trimIndent(),
		)

	private val pins =
		PinnedVersions.ofCatalog(catalog, listOf(report)) {
			if (it ==
				"ktlint"
			) {
				listOf("1.7.2", "1.8.0")
			} else {
				null
			}
		}

	private fun pin(name: String) = pins.single { it.name == name }

	@Test
	fun `a library has the fix of its line and the newest version, whichever of its modules says so`() {
		assertEquals(Pin("spring-boot", "4.1.2", fix = "4.1.4", newest = "4.2.1"), pin("spring-boot"))
		assertEquals(Pin("mockk", "1.14.13", fix = null, newest = null), pin("mockk"))
	}

	@Test
	fun `a version Spring Boot sets says so`() {
		assertEquals(Pin("kotlin", "2.3.21", fix = null, newest = "2.5.0", remark = "set by Spring Boot"), pin("kotlin"))
	}

	@Test
	fun `another major version of Scala is not offered`() {
		assertEquals(Pin("scala", "2.13.18", fix = null, newest = null), pin("scala"))
	}

	@Test
	fun `what nobody could say is not checked, never up to date`() {
		assertFalse(pin("gone").checked)
		assertTrue(pin("ktlint").checked)
		assertFalse(PinnedVersions.ofCatalog(catalog, listOf(report)) { null }.single { it.name == "ktlint" }.checked)
	}

	@Test
	fun `each version from GitHub has a repository to ask`() {
		val catalog = Catalog.parse("tailwind = \"4.3.5\"\ndaisyui = \"5.8.3\"")

		val pins =
			PinnedVersions.ofCatalog(catalog, listOf(report)) {
				if (it in
					PinnedVersions.ON_GITHUB
				) {
					listOf("9.0.0")
				} else {
					null
				}
			}

		assertEquals(listOf("9.0.0", "9.0.0"), pins.map { it.newest })
	}

	@Test
	fun `published versions compare by number, within the same variant, without pre-releases`() {
		assertEquals(
			Pin("x", "18.9", fix = "18.10", newest = "19.1"),
			PinnedVersions.among("x", "18.9", listOf("18.8", "18.10", "18.10-alpine", "19.1", "19.2-rc1", "20", "latest")),
		)
		assertEquals(
			Pin("x", "4.3.0-scala2.13", fix = null, newest = null),
			PinnedVersions.among(
				"x",
				"4.3.0-scala2.13",
				listOf("4.4.0-preview1-scala2.13", "4.4.0-scala2.13-r", "4.2.9-scala2.13"),
			),
		)
		assertEquals(
			Pin("x", "v2.7.0", fix = "v2.7.1", newest = "v2.8.1"),
			PinnedVersions.among("x", "v2.7.0", listOf("v2.7.1", "v2.8.1", "v2.8.1-arm64", "2.9.0")),
		)
	}

	@Test
	fun `an image is found in every file that names it, and different tags stand apart`() {
		val files =
			mapOf(
				"compose.yaml" to "image: postgres:18.6\n url: jdbc:postgresql://postgres:5432/greedy\n image: postgres:18.6",
				"TestStack.kt" to "PostgreSQLContainer(\"postgres:18.5\")",
				"Dockerfile" to "FROM apache/spark:4.3.0-scala2.13-java21-ubuntu",
				"Makefile" to "IMAGE := ghcr.io/google/osv-scanner:v2.7.0\nOTHER := minlag/mermaid-cli:11.17.1",
				"build.gradle.kts" to
					"paketobuildpacks/ubuntu-resolute-builder:0.1.93 paketobuildpacks/ubuntu-resolute-run-tiny:0.0.68",
			)

		val published =
			mapOf(
				"postgres" to listOf("18.7"),
				"spark image" to listOf("4.3.0"),
				"mermaid-cli" to listOf("12.0.1"),
				"app builder" to listOf("0.1.94", "latest"),
				"app run image" to listOf("0.0.68"),
			)
		val pins = PinnedVersions.ofImages(files) { published[it.name] }

		assertEquals(
			listOf(
				Pin("postgres", "18.6", fix = "18.7", newest = "18.7", remark = "compose.yaml"),
				Pin("postgres", "18.5", fix = "18.7", newest = "18.7", remark = "TestStack.kt"),
				Pin("spark image", "4.3.0-scala2.13-java21-ubuntu", fix = null, newest = null, remark = "Dockerfile"),
				Pin("osv-scanner", "v2.7.0", fix = null, newest = null, checked = false, remark = "Makefile"),
				Pin("mermaid-cli", "11.17.1", fix = null, newest = "12.0.1", remark = "Makefile"),
				Pin("app builder", "0.1.93", fix = "0.1.94", newest = "0.1.94", remark = "build.gradle.kts"),
				Pin("app run image", "0.0.68", fix = null, newest = null, remark = "build.gradle.kts"),
			),
			pins,
		)
	}

	@Test
	fun `an image that no file names any more is an error, not a line less`() {
		assertThrows(
			IllegalStateException::class.java,
		) { PinnedVersions.ofImages(mapOf("compose.yaml" to "")) { emptyList() } }
	}

	@Test
	fun `the wrapper's Gradle and the versions plugin come from the report`() {
		assertEquals(Pin("gradle", "9.9.0", fix = "9.9.4", newest = "9.9.4"), report.gradle())
	}

	@Test
	fun `the table lists what is newer, then counts the rest`() {
		val table =
			PinnedVersions.table(
				listOf(
					Pin("spring-boot", "4.1.2", "4.1.4", "4.2.1"),
					Pin("mockk", "1.14.13", null, null),
					Pin("kotlin", "2.3.21", null, "2.5.0", remark = "set by Spring Boot"),
					Pin("osv-scanner", "v2.7.0", null, null, checked = false),
				),
			)

		assertEquals(
			"""
			|              now     fix    newest
			| spring-boot  4.1.2   4.1.4  4.2.1
			| kotlin       2.3.21  -      2.5.0   set by Spring Boot
			|
			|Up to date: 1. Not checked: 1 (osv-scanner).
			""".trimMargin(),
			table,
		)
	}

	@Test
	fun `every version of this repository's catalog can be checked`() {
		val text = File(checkNotNull(System.getProperty("greedy.catalog"))).readText()
		val real = Catalog.parse(text)

		assertTrue(real.versions.size > 20, "versions read: ${real.versions.keys}")
		assertEquals(emptySet<String>(), real.versions.keys - real.modules.keys - PinnedVersions.WITHOUT_LIBRARY.keys)
	}
}
