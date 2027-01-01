package org.kduda.greedy.build

import org.gradle.api.internal.TaskInternal
import org.gradle.api.internal.TaskOutputsInternal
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

	@JUnitTest
	fun `an integration test task may be up to date`() {
		val project = project()
		val integrationTest = project.tasks.register("integrationTest", Test::class.java).get()

		integrationTest.applyGreedyIntegrationTestDefaults(project)

		assertTrue(upToDateAllowed(integrationTest))
	}

	@JUnitTest
	fun `what the Spark image is built from is an input of an integration test task`() {
		val settings = root.resolve("docker/spark/spark-defaults.conf").apply { parentFile.mkdirs() }
		settings.writeText("spark.ui.enabled true")
		val project = project()
		val integrationTest = project.tasks.register("integrationTest", Test::class.java).get()

		integrationTest.applyGreedyIntegrationTestDefaults(project)

		val inputs =
			integrationTest.inputs.files.files
				.map { it.canonicalFile }
		assertTrue(settings.canonicalFile in inputs, "inputs of integrationTest: $inputs")
	}

	@JUnitTest
	fun `a unit test task may be up to date`() {
		val test = project().tasks.named("test", Test::class.java).get()

		test.applyGreedyTestDefaults(test.project)

		assertTrue(upToDateAllowed(test))
	}

	private fun project() =
		ProjectBuilder
			.builder()
			.withProjectDir(root)
			.build()
			.also { it.plugins.apply("java") }

	/** Whether Gradle may skip the task as up to date: every `outputs.upToDateWhen` spec holds. */
	private fun upToDateAllowed(task: Test): Boolean =
		(task.outputs as TaskOutputsInternal).upToDateSpec.isSatisfiedBy(task as TaskInternal)
}
