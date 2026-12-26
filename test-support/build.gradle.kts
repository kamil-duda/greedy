// Test helpers shared by the spark-rules and app test suites. JUnit is compileOnly: each suite brings its own JUnit
// Platform (1.13 under ScalaTest in spark-rules, JUnit 6 in app), so nothing here pulls JUnit 6 onto spark-rules.
// Testcontainers core (SparkConnectContainer) has no JUnit dependency since 2.0.

plugins {
	id("greedy.kotlin")
}

dependencies {
	// SparkConnectContainer extends GenericContainer, so its users compile against Testcontainers
	api(libs.testcontainers)
	// TestStack.postgres is a PostgreSQLContainer
	api(libs.testcontainers.postgresql)
	implementation(libs.jackson.databind)
	implementation(libs.fastcsv)
	compileOnly(platform(libs.junit.bom))
	compileOnly(libs.junit.jupiter.api)

	// Kotest 6 pulls kotlin-reflect 2.2.21; the BOM keeps every Kotlin artifact at the catalog's version
	testImplementation(platform(libs.kotlin.bom))
	testImplementation(platform(libs.junit.bom))
	testImplementation(libs.junit.jupiter)
	testImplementation(libs.junit.platform.testkit)
	testImplementation(libs.kotest.assertions.core)
	testRuntimeOnly(libs.junit.platform.launcher)
	constraints {
		testImplementation(libs.assertj.core) { because("junit-platform-testkit brings 3.27.6, which has CVE-2026-24400") }
	}
}
