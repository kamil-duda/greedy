package org.kduda.greedy.build

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class TailwindBuildTest {
	@TempDir
	lateinit var directory: File

	private val downloads get() = directory.resolve("downloads").apply { mkdirs() }
	private val target get() = directory.resolve("target").apply { mkdirs() }

	private fun download(
		name: String,
		text: String,
	) = downloads.resolve(name).apply { writeText(text) }

	@Test
	fun `files with the right checksums get their names`() {
		TailwindBuild.place(
			listOf(download("tool-1.0.exe", "abc"), download("x", "")),
			mapOf("tool" to ABC, "empty" to EMPTY),
			target,
		)

		assertEquals("abc", target.resolve("tool").readText())
		assertEquals("", target.resolve("empty").readText())
	}

	@Test
	fun `a file with another checksum stops the build and leaves nothing to run`() {
		val problem =
			assertThrows(GradleException::class.java) {
				TailwindBuild.place(
					listOf(download("tool", "abd"), download("x", "")),
					mapOf("tool" to ABC, "empty" to EMPTY),
					target,
				)
			}

		assertTrue("tool has the SHA-256 a52d159f" in problem.message!!, problem.message)
		assertTrue("nothing has the SHA-256 of tool" in problem.message!!, problem.message)
		assertEquals(emptyList<String>(), target.list()!!.toList())
	}

	@Test
	fun `a file that is not there stops the build`() {
		assertThrows(GradleException::class.java) { TailwindBuild.place(emptyList(), mapOf("tool" to ABC), target) }
	}

	private companion object {
		const val ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
		const val EMPTY = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
	}
}
