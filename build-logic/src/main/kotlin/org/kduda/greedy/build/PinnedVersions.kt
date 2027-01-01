package org.kduda.greedy.build

import groovy.json.JsonSlurper

/**
 * A version written down in this repository: the one in use [now], the newest [fix] in its line and the [newest] of all,
 * null where there is none. A pin that nobody could check says so in [checked].
 */
data class Pin(
	val name: String,
	val now: String,
	val fix: String?,
	val newest: String?,
	val checked: Boolean = true,
	val remark: String = "",
)

/** The version catalog: its versions by key, and the modules (`group:name`) that use each. */
class Catalog(
	val versions: Map<String, String>,
	val modules: Map<String, List<String>>,
) {
	companion object {
		private val version = Regex("""^([\w-]+) = "([^"]+)"$""", RegexOption.MULTILINE)
		private val library = Regex("""module = "([^"]+)", version\.ref = "([^"]+)"""")

		fun parse(toml: String): Catalog =
			Catalog(
				versions = version.findAll(toml).associate { it.groupValues[1] to it.groupValues[2] },
				modules = library.findAll(toml).groupBy({ it.groupValues[2] }, { it.groupValues[1] }),
			)
	}
}

/** The JSON report of the `dependencyUpdates` task. */
class UpdateReport(
	private val pins: Map<String, Pin>,
	private val gradle: Pin,
) {
	/** What the report says of [module] (`group:name`), or null when it does not know. */
	fun of(module: String): Pin? = pins[module]

	fun gradle(): Pin = gradle

	companion object {
		fun parse(json: String): UpdateReport {
			val report = JsonSlurper().parseText(json) as Map<*, *>
			val pins = listOf("current", "exceeded", "outdated").flatMap { dependencies(report, it) }.associateBy { it.name }
			return UpdateReport(pins, gradle(report.getValue("gradle")))
		}

		private fun dependencies(
			report: Map<*, *>,
			section: String,
		): List<Pin> =
			(report.getValue(section)["dependencies"] as List<*>).map { dependency ->
				val available = (dependency as Map<*, *>)["available"] as Map<*, *>?
				Pin(
					name = "${dependency["group"]}:${dependency["name"]}",
					now = "${dependency["version"]}",
					fix = available?.get("patch") as String?,
					newest = available?.get("milestone") as String?,
				)
			}

		private fun gradle(node: Map<*, *>): Pin {
			val now = "${node.getValue("running")["version"]}"
			val current = node.getValue("current")
			val failed = current["isFailure"] == true
			return PinnedVersions.among("gradle", now, if (failed) null else listOf("${current["version"]}"))
		}

		private fun Map<*, *>.getValue(key: String): Map<*, *> =
			checkNotNull(this[key] as Map<*, *>?) {
				"no $key in the report"
			}
	}
}

/** A Docker image this repository names in its files, and the registry that lists its tags. */
data class Image(
	val name: String,
	val tag: Regex,
	val registry: String,
	val repository: String,
	/** Where the registry gives out anonymous tokens, up to the query's `scope`. */
	val tokens: String,
)

private const val DOCKER_HUB = "registry-1.docker.io"
private const val DOCKER_HUB_TOKENS = "https://auth.docker.io/token?service=registry.docker.io&"
private const val GHCR = "ghcr.io"

/** The versions this repository writes down, compared with the newest ones. */
object PinnedVersions {
	/** Versions no library in the catalog uses, with the module on Maven Central that has the same version. */
	val WITHOUT_LIBRARY =
		mapOf(
			"ktlint" to "com.pinterest.ktlint:ktlint-cli",
			"scalafmt" to "org.scalameta:scalafmt-core_2.13",
			"semanticdb" to "org.scalameta:scalameta_2.13",
			"scoverage" to "org.scoverage:scalac-scoverage-domain_2.13",
		)

	/** Versions of what comes from GitHub, with the repository whose releases have them. */
	val ON_GITHUB = mapOf("tailwind" to "tailwindlabs/tailwindcss", "daisyui" to "saadeghi/daisyui")

	val IMAGES =
		listOf(
			// not the host name in postgres:5432
			Image(
				"postgres",
				Regex("""(?<![\w/])postgres:(\d+\.\d[\w.-]*)"""),
				DOCKER_HUB,
				"library/postgres",
				DOCKER_HUB_TOKENS,
			),
			Image("spark image", Regex("""apache/spark:([\w.-]+)"""), DOCKER_HUB, "apache/spark", DOCKER_HUB_TOKENS),
			Image(
				"osv-scanner",
				Regex("""ghcr\.io/google/osv-scanner:([\w.-]+)"""),
				GHCR,
				"google/osv-scanner",
				"https://$GHCR/token?",
			),
			Image(
				"mermaid-cli",
				Regex("""minlag/mermaid-cli:([\w.-]+)"""),
				DOCKER_HUB,
				"minlag/mermaid-cli",
				DOCKER_HUB_TOKENS,
			),
			paketo("app builder", "ubuntu-resolute-builder"),
			paketo("app run image", "ubuntu-resolute-run-tiny"),
		)

	private fun paketo(
		name: String,
		image: String,
	) = Image(name, Regex("paketobuildpacks/$image:([\\w.-]+)"), DOCKER_HUB, "paketobuildpacks/$image", DOCKER_HUB_TOKENS)

	private val remarks = mapOf("kotlin" to "set by Spring Boot", "junit" to "set by Spring Boot")

	/** Spark needs Scala 2.13, so only a fix counts. */
	private const val SCALA = "scala"

	/** The catalog's versions; [published] lists those of a key no [reports] know, or null when it cannot. */
	fun ofCatalog(
		catalog: Catalog,
		reports: List<UpdateReport>,
		published: (String) -> List<String>?,
	): List<Pin> =
		catalog.versions.map { (key, now) ->
			val known = catalog.modules[key].orEmpty().flatMap { module -> reports.mapNotNull { it.of(module) } }
			val pin = known.firstOrNull { it.newest != null } ?: known.firstOrNull() ?: among(key, now, published(key))
			pin.copy(
				name = key,
				now = now,
				newest = if (key == SCALA) pin.fix else pin.newest,
				remark = remarks[key].orEmpty(),
			)
		}

	/** The images in [files] (text by name), one pin per tag; [tags] lists a repository's, or null when it cannot. */
	fun ofImages(
		files: Map<String, String>,
		tags: (Image) -> List<String>?,
	): List<Pin> =
		IMAGES.flatMap { image ->
			val used =
				files
					.flatMap { (file, text) ->
						image.tag.findAll(text).map { it.groupValues[1] to file }
					}.groupBy({ it.first }, { it.second })
			check(used.isNotEmpty()) { "none of ${files.keys} names the image ${image.repository}" }
			val published = tags(image)
			used.map { (tag, names) -> among(image.name, tag, published).copy(remark = names.distinct().joinToString()) }
		}

	/** [now] among the [published] versions of the same variant; null says that they are not known. */
	fun among(
		name: String,
		now: String,
		published: List<String>?,
	): Pin {
		val current = checkNotNull(Version.parse(now)) { "$name has the version $now, which has no numbers" }
		val newer =
			published
				.orEmpty()
				.mapNotNull(Version::parse)
				.filter { it.variant == current.variant && it > current }
		return Pin(
			name = name,
			now = now,
			fix = newer.filter { it.line == current.line }.maxOrNull()?.text,
			newest = newer.maxOrNull()?.text,
			checked = published != null,
		)
	}

	/** One line for each pin with a newer version, then how many are up to date and which were not checked. */
	fun table(pins: List<Pin>): String {
		val rows =
			pins
				.filter {
					it.newest != null
				}.map { listOf(it.name, it.now, it.fix ?: "-", it.newest.orEmpty(), it.remark) }
		val lines = listOf(listOf("", "now", "fix", "newest", "")) + rows
		val widths = lines.first().indices.map { column -> lines.maxOf { it[column].length } }
		val table =
			lines.map { row ->
				" " + row.mapIndexed { i, cell -> cell.padEnd(widths[i]) }.joinToString("  ").trimEnd()
			}
		val unchecked = pins.filterNot { it.checked }.map { it.name }.distinct()
		val upToDate = pins.count { it.checked && it.newest == null }
		val names = if (unchecked.isEmpty()) "" else unchecked.joinToString(prefix = " (", postfix = ")")
		return (table + "" + "Up to date: $upToDate. Not checked: ${unchecked.size}$names.").joinToString("\n")
	}
}

/** Numbers between a prefix and a suffix, which together name the variant: `v2.7.0`, `18.6-alpine`. */
private class Version(
	val text: String,
	val variant: Pair<String, String>,
	private val numbers: List<Int>,
) : Comparable<Version> {
	/** What a fix keeps: 4.1 of 4.1.2, 18 of 18.6. */
	val line: List<Int> = numbers.take(minOf(2, numbers.size - 1))

	override fun compareTo(other: Version): Int =
		numbers.zip(other.numbers).map { (mine, its) -> mine.compareTo(its) }.firstOrNull { it != 0 }
			?: numbers.size.compareTo(other.numbers.size)

	companion object {
		private val pattern = Regex("""(\D*)(\d{1,9}(?:\.\d{1,9})+)(.*)""")

		fun parse(text: String): Version? =
			pattern.matchEntire(text)?.let { match ->
				val (prefix, numbers, suffix) = match.destructured
				Version(text, prefix to suffix, numbers.split('.').map(String::toInt))
			}
	}
}
