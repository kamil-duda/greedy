package org.kduda.greedy.build

import groovy.json.JsonException
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Prints the versions this repository writes down that have a newer one (see [PinnedVersions]). A report, not a check: it
 * succeeds whatever it finds, and lists what a registry did not answer as not checked.
 */
@DisableCachingByDefault(because = "It asks public registries")
abstract class PinnedVersionsTask : DefaultTask() {
	@get:InputFile
	@get:PathSensitive(PathSensitivity.NONE)
	abstract val catalog: RegularFileProperty

	/** The JSON reports of `dependencyUpdates`, of the build and of build-logic. */
	@get:InputFiles
	@get:PathSensitive(PathSensitivity.NONE)
	abstract val reports: ConfigurableFileCollection

	/** The files that name Docker images. */
	@get:InputFiles
	@get:PathSensitive(PathSensitivity.RELATIVE)
	abstract val imageFiles: ConfigurableFileCollection

	private val http =
		HttpClient
			.newBuilder()
			.followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(TIMEOUT)
			.build()

	@TaskAction
	fun print() {
		val updates = reports.files.map { UpdateReport.parse(it.readText()) }
		val published =
			lookUp(PinnedVersions.WITHOUT_LIBRARY.keys, ::onMavenCentral) + lookUp(PinnedVersions.ON_GITHUB.keys, ::onGitHub)
		val tags = lookUp(PinnedVersions.IMAGES, ::tags)
		val pins =
			PinnedVersions.ofCatalog(Catalog.parse(catalog.get().asFile.readText()), updates, published::get) +
				updates.first().gradle() +
				checkNotNull(updates.firstNotNullOfOrNull { it.of(VERSIONS_PLUGIN) }) { "the reports do not name $VERSIONS_PLUGIN" }
					.copy(name = "versions plugin") +
				PinnedVersions.ofImages(imageFiles.files.associate { it.name to it.readText() }, tags::get)
		println(PinnedVersions.table(pins))
		println(
			"All libraries: " +
				reports.files.joinToString {
					it.relativeTo(project.rootDir).resolveSibling("report.txt").path
				},
		)
	}

	/** Asks about all [keys] at once; null for each that got no answer. */
	private fun <K : Any> lookUp(
		keys: Collection<K>,
		ask: (K) -> List<String>,
	): Map<K, List<String>?> =
		keys
			.parallelStream()
			.map { key ->
				key to
					try {
						ask(key)
					} catch (e: IOException) {
						logger.info("No versions for {}", key, e)
						null
					}
			}.toList()
			.toMap()

	private fun onMavenCentral(key: String): List<String> {
		val (group, artifact) = PinnedVersions.WITHOUT_LIBRARY.getValue(key).split(':')
		val metadata = get("https://repo1.maven.org/maven2/${group.replace('.', '/')}/$artifact/maven-metadata.xml").body()
		val versions = VERSION.findAll(metadata).map { it.groupValues[1] }.toList()
		return versions.ifEmpty { throw IOException("Maven Central's answer for $key names no version") }
	}

	/** The releases of a repository, without the `v` before the number. */
	private fun onGitHub(key: String): List<String> {
		val url = "https://api.github.com/repos/${PinnedVersions.ON_GITHUB.getValue(key)}/releases?per_page=$RELEASES"
		return (json(get(url)) as List<*>).map { "${(it as Map<*, *>)["tag_name"]}".removePrefix("v") }
	}

	/** Every tag of the image's repository, page by page, with the anonymous token registries ask for. */
	private fun tags(image: Image): List<String> {
		val token = "${(json(get("${image.tokens}scope=repository:${image.repository}:pull")) as Map<*, *>)["token"]}"
		val pages =
			generateSequence(get("https://${image.registry}/v2/${image.repository}/tags/list?n=$PAGE", token)) { page ->
				page.headers().firstValue("link").orElse(null)?.let { link ->
					get(page.uri().resolve(link.substringAfter('<').substringBefore('>')).toString(), token)
				}
			}
		return pages.flatMap { (json(it) as Map<*, *>)["tags"] as List<*> }.map { "$it" }.toList()
	}

	private fun json(response: HttpResponse<String>): Any =
		try {
			JsonSlurper().parseText(response.body())
		} catch (e: JsonException) {
			throw IOException("${response.uri()} did not answer with JSON", e)
		}

	private fun get(
		url: String,
		token: String? = null,
	): HttpResponse<String> {
		val request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT)
		if (token != null) request.header("Authorization", "Bearer $token")
		val response = http.send(request.build(), HttpResponse.BodyHandlers.ofString())
		if (response.statusCode() != OK) throw IOException("$url answered ${response.statusCode()}")
		return response
	}

	private companion object {
		val TIMEOUT: Duration = Duration.ofSeconds(10)
		val VERSION = Regex("<version>([^<]+)</version>")
		const val PAGE = 1000
		const val RELEASES = 100
		const val OK = 200
		const val VERSIONS_PLUGIN = "io.github.ben-manes.versions:io.github.ben-manes.versions.gradle.plugin"
	}
}
