// Scala modules (spark-rules): Scala 2.13 on a JDK 21 toolchain, ScalaTest on JUnit Platform, dependency locking,
// scoverage thresholds.

import org.kduda.greedy.build.SPARK_CLASSIC_JVM_ARGS
import org.kduda.greedy.build.ScoverageMeasurements
import org.kduda.greedy.build.applyGreedyTestDefaults
import org.kduda.greedy.build.lockAllDependencies
import org.scoverage.CoverageType
import org.scoverage.ScoverageExtension
import java.math.BigDecimal

plugins {
	scala
	id("com.diffplug.spotless")
	// Before scalafix, so that scalafix sees the scoverage source set it is told to ignore
	id("org.scoverage")
	id("io.github.cosmicsilence.scalafix")
}

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

val libs = the<VersionCatalogsExtension>().named("libs")
val scalaRelease = libs.findVersion("scala").get().requiredVersion

scala {
	// Set rather than inferred from the classpath, so the compiler resolves through the locked scalaToolchain
	// configurations instead of an unlocked detached one
	scalaVersion = scalaRelease
}

dependencies {
	// Not strictly: Scala 2.13 is not forward binary compatible, so a dependency asking for a newer scala-library must
	// win. The lock still fails an upward catalog change made without `make lock`; a lower catalog value resolving to
	// the locked version is the lock doing its job.
	"implementation"(libs.findLibrary("scala-library").get())
}

lockAllDependencies()

spotless {
	scala {
		target("src/**/*.scala")
		scalafmt(libs.findVersion("scalafmt").get().requiredVersion).configFile(rootProject.file(".scalafmt.conf"))
	}
	kotlinGradle {
		target("*.gradle.kts")
		ktlint(libs.findVersion("ktlint").get().requiredVersion)
	}
}

scalafix {
	configFile.set(rootProject.file(".scalafix.conf"))
	// scoverage compiles the main sources a second time, instrumented, without SemanticDB
	ignoreSourceSets.add("scoverage")
	semanticdb {
		autoConfigure.set(true)
		version.set(libs.findVersion("semanticdb").get().requiredVersion)
	}
}

tasks.withType<ScalaCompile>().configureEach {
	scalaCompileOptions.additionalParameters =
		listOf("-deprecation", "-feature", "-unchecked", "-Xlint", "-Wunused:imports,privates,locals", "-Werror")
}

tasks.withType<Test>().configureEach {
	// The scalatestplus engine depends on the Jupiter engine; only ScalaTest suites run here
	useJUnitPlatform {
		includeEngines("scalatest")
	}
	maxHeapSize = "2g"
	applyGreedyTestDefaults(project)
}

tasks.named<Test>("test") {
	jvmArgs(SPARK_CLASSIC_JVM_ARGS)
}

// Coverage of the unit tests (`test`): checkScoverage is part of `check`
scoverage {
	scoverageVersion.set(libs.findVersion("scoverage").get().requiredVersion)
	checks.add(coverageCheck(CoverageType.Line, "0.95"))
	checks.add(coverageCheck(CoverageType.Branch, "0.90"))
}

fun coverageCheck(
	type: CoverageType,
	rate: String,
) = ScoverageExtension.CheckConfig().apply {
	coverageType = type
	minimumRate = BigDecimal(rate)
}

// The plugin's reportScoverage runs every Test task; integrationTest needs Docker and golden fails until Phase 3, so the
// report checkScoverage reads comes from `test` alone. After the plugin's own afterEvaluate, which wires all of them.
afterEvaluate {
	tasks.named("reportScoverage") {
		setDependsOn(listOf("reportTestScoverage"))
		// The plugin declares the measurement directory by path only, which leaves the report up to date after new runs
		inputs.dir(scoverage.dataDir).withPropertyName("scoverageData").withPathSensitivity(PathSensitivity.RELATIVE)
	}
}

// The plugin never removes measurements, so a run would add to those of earlier runs (of removed tests, or of an earlier
// compile with other statement ids). Each `test` run starts from none.
//
// The build cache: the measurements are no output of `test` (they land in the plugin's data directory), so `test` saves
// a copy of them as its own output, and the report puts that copy in place of whatever the data directory holds. The
// plugin reruns `test`, and never takes it from the cache, while the data directory holds no measurement file at all
// (after `clean`); compileScoverageScala leaves an empty one there, which the cache restores with scoverage.coverage.
val testMeasurements = layout.buildDirectory.dir("scoverage-test-measurements")

tasks.named("compileScoverageScala") {
	val placeholder = scoverage.dataDir.map { it.resolve(ScoverageMeasurements.PLACEHOLDER) }
	outputs.file(placeholder).withPropertyName("scoverageMeasurementsPlaceholder")
	doLast { placeholder.get().writeText("") }
}

tasks.named<Test>("test") {
	val dataDir = scoverage.dataDir
	val saved = testMeasurements
	outputs.dir(saved).withPropertyName("scoverageMeasurements")
	doFirst { ScoverageMeasurements.clear(dataDir.get()) }
	doLast { ScoverageMeasurements.save(dataDir.get(), saved.get().asFile) }
}

afterEvaluate {
	tasks.named("reportTestScoverage") {
		val dataDir = scoverage.dataDir
		val saved = testMeasurements
		inputs.dir(saved).withPropertyName("scoverageTestMeasurements").withPathSensitivity(PathSensitivity.RELATIVE)
		doFirst { ScoverageMeasurements.restore(saved.get().asFile, dataDir.get()) }
	}
}

tasks.named("check") {
	dependsOn("checkScoverage")
}
