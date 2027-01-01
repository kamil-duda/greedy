import com.diffplug.gradle.spotless.SpotlessExtension
import com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask
import org.kduda.greedy.build.PinnedVersionsTask

// Modules: spark-rules (Scala), test-support and app (Kotlin), conventions in build-logic.

plugins {
	// clean also deletes the root build/ (the stamp of `make test-one`)
	base
	// Puts build-logic and the plugins it depends on into the root class loader: every module then shares one copy
	// of the Kotlin Gradle plugin and applies third-party plugins by id without a version.
	id("greedy.kotlin") apply false
	id("greedy.scala") apply false
}

// Applied by id here, not in the plugins block: the plugin comes from build-logic's classpath, which the plugins
// block of this same build file does not search
apply(plugin = "com.diffplug.spotless")

val ktlintVersion =
	the<VersionCatalogsExtension>()
		.named("libs")
		.findVersion("ktlint")
		.get()
		.requiredVersion

configure<SpotlessExtension> {
	// The build scripts of the root project and of build-logic, and build-logic's Kotlin sources
	kotlinGradle {
		target("*.gradle.kts", "build-logic/*.gradle.kts", "build-logic/src/**/*.gradle.kts")
		ktlint(ktlintVersion)
	}
	kotlin {
		target("build-logic/src/**/*.kt")
		ktlint(ktlintVersion)
	}
}

// The tests of the convention plugins and of the collect guard live in build-logic, an included build
tasks.named("check") {
	dependsOn(gradle.includedBuild("build-logic").task(":test"))
}

// `make deps-updates`: stable releases only (no alpha, beta, RC, milestone, snapshot or preview); every project of this
// build inherits the setting
tasks.named<DependencyUpdatesTask>("dependencyUpdates") {
	rejectPreReleases = true
	outputFormatter = "json,plain"
}

// The short answer: of the versions written down in this repository, those with a newer one. build-logic is a build of
// its own, so `make deps-updates` writes its report first.
tasks.register<PinnedVersionsTask>("pinnedVersions") {
	group = "help"
	description = "Lists the pinned versions, Docker images included, that have a newer one"
	dependsOn("dependencyUpdates")
	catalog = layout.projectDirectory.file("gradle/libs.versions.toml")
	reports.from("build/dependencyUpdates/report.json", "build-logic/build/dependencyUpdates/report.json")
	imageFiles.from(
		"app/build.gradle.kts",
		"compose.yaml",
		"docker/spark/Dockerfile",
		"Makefile",
		"test-support/src/main/kotlin/org/kduda/greedy/testing/containers/TestStack.kt",
	)
}
