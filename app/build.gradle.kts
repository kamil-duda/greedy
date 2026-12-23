// The web application (Spring Boot): health endpoint, the PostgreSQL schema (Flyway, at startup) and the Spark Connect
// client. `test` runs without Docker; `integrationTest` runs the classes named *IT against PostgreSQL and Spark Connect
// in Testcontainers containers.

import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.kduda.greedy.build.SPARK_CONNECT_JVM_ARG
import org.kduda.greedy.build.applyGreedyIntegrationTestDefaults

plugins {
	id("greedy.kotlin")
	id("org.jetbrains.kotlin.plugin.spring")
	id("org.springframework.boot")
	id("org.jetbrains.kotlinx.kover")
}

dependencies {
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
		// The client brings log4j as an SLF4J binding, which clashes with Spring Boot's log4j-to-slf4j (Phase 1);
		// log4j-core itself stays: the client loads its classes at runtime
		exclude(group = "org.apache.logging.log4j", module = "log4j-slf4j2-impl")
		// jcl-over-slf4j duplicates org.apache.commons.logging, which commons-logging already provides
		exclude(group = "org.slf4j", module = "jcl-over-slf4j")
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
	testRuntimeOnly(libs.junit.platform.launcher)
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
// of the 10 MB the buildpack leaves, Arrow gets none and every search fails ("... access sun.misc.Unsafe").
tasks.bootBuildImage {
	imageName.set("greedy-app:dev")
	environment.set(
		mapOf(
			"BP_JVM_VERSION" to "21",
			"BPE_DELIM_JAVA_TOOL_OPTIONS" to " ",
			"BPE_APPEND_JAVA_TOOL_OPTIONS" to "$SPARK_CONNECT_JVM_ARG -XX:MaxDirectMemorySize=128M",
		),
	)
}
