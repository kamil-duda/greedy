// The web application (Spring Boot): health endpoint, the PostgreSQL schema (Flyway, at startup) and the Spark Connect
// client. `test` runs without Docker; `integrationTest` runs the classes named *IT against PostgreSQL and Spark Connect
// in Testcontainers containers.

import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.kduda.greedy.build.SPARK_CONNECT_JVM_ARG
import org.kduda.greedy.build.TailwindBuild
import org.kduda.greedy.build.applyGreedyIntegrationTestDefaults

plugins {
	id("greedy.kotlin")
	id("org.jetbrains.kotlin.plugin.spring")
	id("org.springframework.boot")
	id("org.jetbrains.kotlinx.kover")
}

// What the pages load besides the app's own scripts. The two libraries are taken out of their WebJars at build time, so
// the app serves these files and nothing else of the jars; Tailwind and daisyUI only write the stylesheet.
val browserLibraries: Configuration by configurations.creating { isTransitive = false }
val styleTools: Configuration by configurations.creating { isTransitive = false }

/** Tailwind's program for this machine, by the name of its file on GitHub. */
val tailwindProgram =
	run {
		val os = System.getProperty("os.name").lowercase()
		val arch = if (System.getProperty("os.arch") in setOf("aarch64", "arm64")) "arm64" else "x64"
		"tailwindcss-${if ("mac" in os) "macos" else "linux"}-$arch"
	}

/** From the releases on GitHub: a new version in the catalog needs new ones. */
val styleToolChecksums =
	mapOf(
		"tailwindcss-macos-arm64" to "f3f4f5d1727e2b693b8f1c9a1492b5dd87008c86ea286bee1589cb458e6235fc",
		"tailwindcss-linux-arm64" to "ffcd0d21dbd7c605dc12743ff0c0b47debc963c86b399674084c1c8f2c96ecad",
		"tailwindcss-linux-x64" to "e47695cee3f0d90623a91f3939b08bdee610eb5ad99340adff9d4145b284d6cc",
		"daisyui.mjs" to "b1e758e7a719ca213ec51b2ebcc58678dd5b79a845b2853cb8a7426b53680762",
		"daisyui-theme.mjs" to "e3dc6a029c5e98dadb1eb108aa7559dfc6dbe35b0334677093ce044f93e3197c",
	)

fun release(
	library: Provider<MinimalExternalModuleDependency>,
	file: String,
) = library.map { "${it.module}:${it.version}:$file@file" }

dependencies {
	browserLibraries(libs.htmx)
	browserLibraries(libs.tus.js.client)
	styleTools(release(libs.tailwind, tailwindProgram))
	styleTools(release(libs.daisyui, "daisyui.mjs"))
	styleTools(release(libs.daisyui, "daisyui-theme.mjs"))

	implementation(platform(libs.spring.boot.dependencies))
	implementation(libs.spring.boot.starter.webmvc)
	implementation(libs.spring.boot.starter.actuator)
	implementation(libs.spring.boot.starter.jdbc)
	implementation(libs.spring.boot.starter.flyway)
	implementation(libs.spring.boot.starter.security)
	implementation(libs.spring.boot.starter.thymeleaf)
	runtimeOnly(libs.flyway.database.postgresql)
	implementation(libs.kotlin.reflect)
	implementation(project(":spark-rules"))
	implementation(libs.spark.connect.client) {
		// The client brings log4j as an SLF4J binding, which clashes with Spring Boot's log4j-to-slf4j;
		// log4j-core itself stays: the client loads its classes at runtime
		exclude(group = "org.apache.logging.log4j", module = "log4j-slf4j2-impl")
		// jcl-over-slf4j duplicates org.apache.commons.logging, which commons-logging already provides
		exclude(group = "org.slf4j", module = "jcl-over-slf4j")
	}
	constraints {
		implementation(libs.jline) { because("Spark's client brings 3.29.0, which has known vulnerabilities") }
	}
	// The app copies rows in with pgjdbc's COPY API
	implementation(libs.postgresql)
	implementation(libs.fastcsv)
	implementation(libs.tus.java.server)
	// developmentOnly (bootRun's classpath only) does not extend implementation, so it needs the BOM too
	developmentOnly(platform(libs.spring.boot.dependencies))
	developmentOnly(libs.spring.boot.devtools)

	testImplementation(libs.spring.boot.starter.webmvc.test) {
		// MockK replaces Mockito in this project; without it no test JVM self-attaches Mockito's agent
		exclude(group = "org.mockito")
	}
	testImplementation(libs.spring.boot.starter.security.test) {
		exclude(group = "org.mockito")
	}
	testImplementation(libs.spring.boot.testcontainers)
	testImplementation(libs.testcontainers.postgresql)
	testImplementation(project(":test-support"))
	testImplementation(libs.kotest.assertions.core)
	testImplementation(libs.mockk)
	testImplementation(libs.playwright)
	testRuntimeOnly(libs.junit.platform.launcher)
}

val libraries by tasks.registering(Sync::class) {
	description = "Takes the scripts the pages load out of their WebJars, tus-js-client's licence with it."
	into(layout.buildDirectory.dir("generated/libraries"))
	into("static/assets") {
		from(browserLibraries.elements.map { jars -> jars.map { zipTree(it) } })
		include("**/dist/htmx.min.js", "**/dist/tus.min.js", "**/tus-js-client/*/LICENSE")
		eachFile { path = "static/assets/" + if (name == "LICENSE") "tus.LICENSE.txt" else name }
		includeEmptyDirs = false
	}
}

val styles by tasks.registering(TailwindBuild::class) {
	description = "Writes the stylesheet of the pages with Tailwind CSS and daisyUI."
	stylesheet = layout.projectDirectory.file("src/main/styles/app.css")
	sources.from(
		fileTree("src/main/resources") {
			include("templates/**/*.html", "static/**/*.js")
		},
	)
	tools.from(styleTools)
	program = tailwindProgram
	checksums = styleToolChecksums.filterKeys { it == tailwindProgram || !it.startsWith("tailwindcss-") }
	target = "static/assets/app.css"
	output = layout.buildDirectory.dir("generated/styles")
}

sourceSets.main {
	resources.srcDir(libraries)
	resources.srcDir(styles)
}

// Both need the local stack and minutes; each has a task of its own
val measurements = "org/kduda/greedy/app/measure/**"
val acceptanceTests = "org/kduda/greedy/app/acceptance/**"

tasks.test {
	exclude("**/*IT.class", measurements, acceptanceTests)
}

tasks.register<Test>("integrationTest") {
	description = "Runs the classes named *IT against PostgreSQL and Spark Connect in Testcontainers containers."
	val testSourceSet = sourceSets.test.get()
	testClassesDirs = testSourceSet.output.classesDirs
	classpath = testSourceSet.runtimeClasspath
	include("**/*IT.class")
	applyGreedyIntegrationTestDefaults(project)
	// BrowserStack runs the browser of the same version
	systemProperty("greedy.playwright", libs.versions.playwright.get())
}

/** A Test task on the local stack, which takes the passwords in .env from the environment; it always runs. */
fun registerStackTest(
	name: String,
	classes: String,
	what: String,
) = tasks.register<Test>(name) {
	description = what
	group = "verification"
	val testSourceSet = sourceSets.test.get()
	testClassesDirs = testSourceSet.output.classesDirs
	classpath = testSourceSet.runtimeClasspath
	include(classes)
	jvmArgs(SPARK_CONNECT_JVM_ARG)
	outputs.upToDateWhen { false }
	testLogging {
		showStandardStreams = true
		exceptionFormat = TestExceptionFormat.FULL
	}
}

// make db-up; set -a; . ./.env; set +a; ./gradlew :app:measureStorage
registerStackTest(
	"measureStorage",
	measurements,
	"Measures storing, preparing and deleting a 4 GiB dataset on the local stack's PostgreSQL.",
)

// make acceptance
registerStackTest(
	"acceptance",
	acceptanceTests,
	"Runs heuristics on datasets stored in the local stack's PostgreSQL, on its Spark services.",
).configure { mustRunAfter(":spark-rules:acceptance") }

// Coverage of the unit tests (`test`) over the packages that hold the app's logic; koverVerify is part of `check`.
// Kover runs every Test task it is not told to leave out, so the ones that need Docker or the local stack are named
// here: `check` runs without both. Classes that only talk to PostgreSQL or Spark carry @CoveredByIntegrationTests: the
// *IT classes cover them.
kover {
	currentProject {
		instrumentation {
			disabledForTestTasks.addAll("integrationTest", "acceptance", "measureStorage")
		}
	}
	reports {
		filters {
			includes {
				packages(
					"org.kduda.greedy.app.accounts",
					"org.kduda.greedy.app.domain",
					"org.kduda.greedy.app.datasets",
					"org.kduda.greedy.app.runs",
					"org.kduda.greedy.app.export",
					"org.kduda.greedy.app.security",
					"org.kduda.greedy.app.web",
				)
			}
			excludes {
				annotatedBy("org.kduda.greedy.app.CoveredByIntegrationTests")
			}
		}
		verify {
			rule("app logic") {
				minBound(95, CoverageUnit.LINE)
				minBound(90, CoverageUnit.BRANCH)
			}
		}
	}
}

tasks.bootRun {
	jvmArgs(SPARK_CONNECT_JVM_ARG)
}

// Image greedy-app:dev (`make image`): Paketo buildpacks on JDK 21. The Connect client needs java.nio opened for Arrow;
// the buildpack's JAVA_TOOL_OPTIONS is appended to, with a space as the delimiter. The client also needs direct memory:
// of the 10 MB the buildpack leaves, Arrow gets none and every search fails ("... access sun.misc.Unsafe"). The bindings
// for Spring Cloud, which we do not use, keep an app on Spring Boot 4.2 from starting.
tasks.bootBuildImage {
	imageName.set("greedy-app:dev")
	// Spring Boot names both without a version, so the same commit would give another image on another day. They are
	// raised together: the builder brings the JDK and the steps, the run image the system under the app
	builder.set("paketobuildpacks/ubuntu-resolute-builder:0.1.94")
	runImage.set("paketobuildpacks/ubuntu-resolute-run-tiny:0.0.68")
	environment.set(
		mapOf(
			"BP_JVM_VERSION" to "21",
			"BP_SPRING_CLOUD_BINDINGS_DISABLED" to "true",
			"BPE_DELIM_JAVA_TOOL_OPTIONS" to " ",
			"BPE_APPEND_JAVA_TOOL_OPTIONS" to "$SPARK_CONNECT_JVM_ARG -XX:MaxDirectMemorySize=128M",
		),
	)
}
