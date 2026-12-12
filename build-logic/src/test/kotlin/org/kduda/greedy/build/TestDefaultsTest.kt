package org.kduda.greedy.build

import org.gradle.api.internal.TaskInternal
import org.gradle.api.internal.TaskOutputsInternal
import org.gradle.api.tasks.testing.Test
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertFalse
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
	fun `a unit test task may come from the build cache`() {
		val test = project().tasks.named("test", Test::class.java).get()

		test.applyGreedyTestDefaults(test.project)

		assertTrue(cacheable(test))
	}

	@JUnitTest
	fun `an integration test task never comes from the build cache`() {
		val project = project()
		val integrationTest = project.tasks.register("integrationTest", Test::class.java).get()

		integrationTest.applyGreedyIntegrationTestDefaults(project)

		assertFalse(cacheable(integrationTest))
	}

	@JUnitTest
	fun `an integration test task is never up to date`() {
		val project = project()
		val integrationTest = project.tasks.register("integrationTest", Test::class.java).get()

		integrationTest.applyGreedyIntegrationTestDefaults(project)

		assertFalse(upToDateAllowed(integrationTest))
	}

	@JUnitTest
	fun `a unit test task may be up to date`() {
		val test = project().tasks.named("test", Test::class.java).get()

		test.applyGreedyTestDefaults(test.project)

		assertTrue(upToDateAllowed(test))
	}

	@JUnitTest
	fun `with -PtestOne a test task never comes from the build cache`() {
		root.resolve("gradle.properties").writeText("testOne=true\n")
		val test = project().tasks.named("test", Test::class.java).get()

		test.applyGreedyTestDefaults(test.project)

		assertFalse(cacheable(test))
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

	/** Whether Gradle may store and load the task's outputs: every `outputs.cacheIf` spec holds. */
	private fun cacheable(task: Test): Boolean =
		(task.outputs as TaskOutputsInternal).cacheIfSpecs.all { it.isSatisfiedBy(task as TaskInternal) }
}
