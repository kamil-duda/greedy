// The rule-induction engine. It compiles against Spark's public API only (spark-sql-api), so it runs unchanged on a
// classic session or over Spark Connect. The same specs run twice: `test` on an in-process classic session,
// `integrationTest` over Spark Connect against a server in a Testcontainers container. The golden corpus runner
// (package org.kduda.greedy.rules.golden) and the engine-vs-reference run on wide generated tables (package
// org.kduda.greedy.rules.differential) run only in `golden`, on a classic session, outside `check`.

import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.kduda.greedy.build.SPARK_CLASSIC_JVM_ARGS
import org.kduda.greedy.build.SPARK_CONNECT_JVM_ARG
import org.kduda.greedy.build.applyGreedyIntegrationTestDefaults

plugins {
	id("greedy.scala")
	id("greedy.collect-guard")
}

// The Spark runtime of `integrationTest`: the Connect client instead of classic Spark (`testRuntimeOnly`, which
// `test` and IDE runs use). The resolvable classpath takes the test dependencies without `testRuntimeOnly`.
val connectTestRuntimeOnly = configurations.dependencyScope("connectTestRuntimeOnly")
val connectTestRuntimeClasspath =
	configurations.resolvable("connectTestRuntimeClasspath") {
		extendsFrom(configurations.testImplementation.get(), configurations.runtimeOnly.get(), connectTestRuntimeOnly.get())
		// The attributes of testRuntimeClasspath, so dependencies resolve to their JVM runtime variants
		attributes {
			val testRuntime = configurations.testRuntimeClasspath.get().attributes
			testRuntime.keySet().forEach { key ->
				@Suppress("UNCHECKED_CAST")
				attribute(key as Attribute<Any>, checkNotNull(testRuntime.getAttribute(key)))
			}
		}
	}

dependencies {
	compileOnly(libs.spark.sql.api)
	constraints {
		compileOnly(libs.jackson.databind) {
			because("Spark brings 2.21.2, which has known vulnerabilities; the engine does not use it")
		}
	}

	testCompileOnly(libs.spark.sql.api)
	testImplementation(project(":test-support"))
	testImplementation(libs.scalatest)
	testImplementation(libs.scalatestplus.junit5)
	testImplementation(libs.scalacheck)
	testImplementation(libs.scalatestplus.scalacheck)
	// AcceptanceSpec reads the Spark driver's REST API
	testImplementation(libs.jackson.databind)
	testRuntimeOnly(libs.spark.sql)
	add(connectTestRuntimeOnly.name, libs.spark.connect.client)
}

tasks.withType<Test>().configureEach {
	// Keeps the ScalaTest engine's JUL INFO lines ("Starting test discovery...") out of the test output
	val julConfig = file("src/test/resources/logging.properties")
	inputs.file(julConfig).withPropertyName("julConfig").withPathSensitivity(PathSensitivity.NONE)
	systemProperty("java.util.logging.config.file", julConfig.absolutePath)
}

val goldenSpecs = "org/kduda/greedy/rules/golden/**"
val differentialSpecs = "org/kduda/greedy/rules/differential/**"
val acceptanceSpecs = "org/kduda/greedy/rules/acceptance/**"

tasks.test {
	systemProperty("greedy.spark.session", "classic")
	exclude(goldenSpecs, differentialSpecs, acceptanceSpecs)
}

tasks.register<Test>("integrationTest") {
	description = "Runs the specs of `test` over Spark Connect, against a server in a Testcontainers container."
	val testOutput = sourceSets.test.get().output
	testClassesDirs = testOutput.classesDirs
	classpath = sourceSets.main.get().output + testOutput + connectTestRuntimeClasspath.get()
	systemProperty("greedy.spark.session", "connect")
	// Every generated table is a round trip to the Connect server; the classic `test` run takes the default 25
	systemProperty("greedy.scalacheck.tests", "5")
	exclude(goldenSpecs, differentialSpecs, acceptanceSpecs)
	applyGreedyIntegrationTestDefaults(project)
}

tasks.register<Test>("acceptance") {
	description =
		"Runs AcceptanceSpec over Spark Connect against the local Spark services (make spark-up): job counts, speed, " +
		"nursery, checkpoint release, concurrent runs."
	group = "verification"
	val testOutput = sourceSets.test.get().output
	testClassesDirs = testOutput.classesDirs
	classpath = sourceSets.main.get().output + testOutput + connectTestRuntimeClasspath.get()
	include(acceptanceSpecs)
	systemProperty("greedy.spark.session", "remote")
	systemProperty("greedy.spark.remote", providers.gradleProperty("spark.remote").getOrElse("sc://localhost:15002"))
	systemProperty("greedy.spark.ui", providers.gradleProperty("spark.ui").getOrElse("http://localhost:4040/api/v1"))
	maxHeapSize = "2g"
	jvmArgs(SPARK_CONNECT_JVM_ARG)
	// Measures a shared server: never up to date, never in parallel with another run
	outputs.upToDateWhen { false }
	testLogging {
		showStandardStreams = true
		exceptionFormat = TestExceptionFormat.FULL
	}
}

// make benchmark: the engine on the local Spark services, its time and memory into docs/benchmarks/engine/<label>.json
tasks.register<JavaExec>("benchmark") {
	description = "Measures the engine on the local Spark services: -Pbenchmark.label=<name> [-Pbenchmark.cases=<regex>]."
	group = "verification"
	classpath = sourceSets.main.get().output + sourceSets.test.get().output + connectTestRuntimeClasspath.get()
	mainClass = "org.kduda.greedy.rules.benchmark.EngineBenchmark"
	systemProperty("greedy.repo.root", rootDir.absolutePath)
	maxHeapSize = "2g"
	jvmArgs(SPARK_CONNECT_JVM_ARG)
	args(
		providers.gradleProperty("benchmark.label").getOrElse(""),
		providers.gradleProperty("benchmark.cases").getOrElse(""),
	)
}

// make benchmark-report: the charts and tables of docs/benchmarks/engine-optimizations.md from the numbers the task above wrote
tasks.register<JavaExec>("benchmarkReport") {
	description =
		"Draws the charts and fills the tables of docs/benchmarks/engine-optimizations.md from the measured numbers."
	group = "verification"
	classpath = sourceSets.main.get().output + sourceSets.test.get().output + connectTestRuntimeClasspath.get()
	mainClass = "org.kduda.greedy.rules.benchmark.BenchmarkReport"
	systemProperty("greedy.repo.root", rootDir.absolutePath)
}

tasks.register<Test>("golden") {
	description = "Runs the golden corpus (golden/) against RuleInduction.induce on a classic session: one test per case."
	group = "verification"
	testClassesDirs =
		sourceSets.test
			.get()
			.output.classesDirs
	classpath = sourceSets.test.get().runtimeClasspath
	include(goldenSpecs, differentialSpecs)
	systemProperty("greedy.spark.session", "classic")
	// WideTablesSpec: the engine against the reference implementation on wide generated tables, 4 at a time
	systemProperty("greedy.scalacheck.tests", providers.gradleProperty("scalacheck.tests").getOrElse("100"))
	systemProperty("greedy.scalacheck.workers", "4")
	// GoldenRulesSpec induces -Pgolden.threads cases at a time (default 8) on as many Spark cores. One JVM: the work is
	// CPU-bound, and the same 190 cases took 124 s in three JVMs with 4 threads each, 102 s in one with 4 and 82 s in
	// one with 8. With 2 GB a JVM inducing 4 cases at a time hit "Not enough memory to build and broadcast" once
	val goldenThreads = providers.gradleProperty("golden.threads").getOrElse("8")
	systemProperty("greedy.golden.threads", goldenThreads)
	systemProperty("greedy.spark.master", "local[$goldenThreads]")
	maxHeapSize = "4g"
	// -Pgolden.jvmArgs="...": further JVM arguments, e.g. -XX:StartFlightRecording=... for a profile
	providers.gradleProperty("golden.jvmArgs").orNull?.let { jvmArgs(it.split(" ")) }
	// make golden G=<regex>: only the cases whose input id matches
	providers.gradleProperty("golden.include").orNull?.let { systemProperty("golden.include", it) }
	jvmArgs(SPARK_CLASSIC_JVM_ARGS)
	shouldRunAfter(tasks.test)
	// One line per failure: the messages list the differing rule lines; stack traces stay in the reports
	testLogging {
		exceptionFormat = TestExceptionFormat.FULL
		showStackTraces = false
	}
}

tasks.register<JavaExec>("goldenUpdate") {
	description =
		"Rewrites the golden outputs that registry change -Pgolden.registry=<n> changes, as the reference implementation " +
		"computes them (-Pgolden.dryRun=true: report only)."
	group = "verification"
	classpath = sourceSets.test.get().runtimeClasspath
	mainClass = "org.kduda.greedy.rules.golden.GoldenUpdate"
	systemProperty("greedy.repo.root", rootDir.absolutePath)
	args(
		listOfNotNull(
			providers.gradleProperty("golden.registry").orNull ?: "",
			"--dry-run".takeIf { providers.gradleProperty("golden.dryRun").orNull == "true" },
		),
	)
}
