package org.kduda.greedy.build

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject

/**
 * Writes the stylesheet of the pages with Tailwind's standalone program: the classes that [sources] use, and what
 * [stylesheet] says. The program and the plugins come from GitHub, where nobody signs them, so nothing of them runs
 * unless its SHA-256 is the one in [checksums].
 *
 * The program finds everything in its working directory: the stylesheet, next to it the plugins under the names they
 * have in [checksums], and the sources under `sources`.
 */
@DisableCachingByDefault(because = "It takes less than a second")
abstract class TailwindBuild
	@Inject
	constructor(
		private val exec: ExecOperations,
		private val files: FileSystemOperations,
	) : DefaultTask() {
		@get:InputFile
		@get:PathSensitive(PathSensitivity.NONE)
		abstract val stylesheet: RegularFileProperty

		@get:InputFiles
		@get:PathSensitive(PathSensitivity.RELATIVE)
		abstract val sources: ConfigurableFileCollection

		@get:InputFiles
		@get:PathSensitive(PathSensitivity.NONE)
		abstract val tools: ConfigurableFileCollection

		/** The SHA-256 of each file of [tools], by the name it gets. */
		@get:Input
		abstract val checksums: MapProperty<String, String>

		/** Which of [checksums] is the program. */
		@get:Input
		abstract val program: Property<String>

		/** The stylesheet's path below [output]. */
		@get:Input
		abstract val target: Property<String>

		@get:OutputDirectory
		abstract val output: DirectoryProperty

		@TaskAction
		fun build() {
			files.delete { delete(temporaryDir) }
			temporaryDir.mkdirs()
			place(tools.files, checksums.get(), temporaryDir)
			val executable = temporaryDir.resolve(program.get()).apply { setExecutable(true) }
			stylesheet.get().asFile.copyTo(temporaryDir.resolve(INPUT))
			files.copy {
				from(sources)
				into(temporaryDir.resolve("sources"))
			}
			val css = output.file(target.get()).get().asFile
			val said = ByteArrayOutputStream()
			val result =
				exec.exec {
					workingDir = temporaryDir
					commandLine(executable.path, "--input", INPUT, "--output", css.path, "--minify")
					standardOutput = said
					errorOutput = said
					isIgnoreExitValue = true
				}
			if (result.exitValue != 0) throw GradleException("Tailwind failed:\n$said")
		}

		companion object {
			private const val INPUT = "input.css"

			/** Copies the [files] into [directory] under their names in [checksums], if every one is what it should be. */
			fun place(
				files: Collection<File>,
				checksums: Map<String, String>,
				directory: File,
			) {
				val names = checksums.entries.associate { (name, sum) -> sum to name }
				val found = files.associateBy { sha256(it) }
				val unknown = found.filterKeys { it !in names }
				val missing = names.filterKeys { it !in found }.values
				if (unknown.isNotEmpty() || missing.isNotEmpty()) {
					throw GradleException(
						"Not what app/build.gradle.kts expects:" +
							unknown.map { (sum, file) -> "\n  ${file.name} has the SHA-256 $sum" }.joinToString("") +
							missing.joinToString("") { "\n  nothing has the SHA-256 of $it" },
					)
				}
				found.forEach { (sum, file) -> file.copyTo(directory.resolve(names.getValue(sum))) }
			}

			private fun sha256(file: File): String {
				val digest = MessageDigest.getInstance("SHA-256")
				file.inputStream().use { input ->
					val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
					generateSequence { input.read(buffer).takeIf { it >= 0 } }.forEach { digest.update(buffer, 0, it) }
				}
				return digest.digest().joinToString("") { "%02x".format(it) }
			}
		}
	}
