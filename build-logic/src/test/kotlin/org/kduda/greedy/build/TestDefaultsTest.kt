package org.kduda.greedy.build

import org.gradle.api.tasks.testing.Test
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.io.TempDir
import java.io.File
import org.junit.jupiter.api.Test as JUnitTest

class TestDefaultsTest {
	@TempDir
	lateinit var root: File

	@JUnitTest
	fun `the golden corpus is an input of every test task, so a change to golden alone reruns it`() {
		val manifest = root.resolve("golden/outputs/manifest.json").apply { parentFile.mkdirs() }
		manifest.writeText("{}")
		val project = ProjectBuilder.builder().withProjectDir(root).build()
		project.plugins.apply("java")
		val test = project.tasks.named("test", Test::class.java).get()

		test.applyGreedyTestDefaults(project)

		// Canonical paths: on macOS the temporary directory is /var/…, which Gradle resolves to /private/var/…
		val inputs =
			test.inputs.files.files
				.map { it.canonicalFile }
		assertTrue(manifest.canonicalFile in inputs, "inputs of test: $inputs")
	}
}
