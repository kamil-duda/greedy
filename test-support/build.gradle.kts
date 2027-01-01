// Test helpers shared by the spark-rules and app test suites. They do not use JUnit, and must not: each suite brings its
// own JUnit Platform (1.14 under ScalaTest in spark-rules, JUnit 6 in app). Testcontainers has no JUnit dependency
// since 2.0.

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

	// Kotest 6 pulls kotlin-reflect 2.2.21; the BOM keeps every Kotlin artifact at the catalog's version
	testImplementation(platform(libs.kotlin.bom))
	testImplementation(platform(libs.junit.bom))
	testImplementation(libs.junit.jupiter)
	testImplementation(libs.kotest.assertions.core)
	testRuntimeOnly(libs.junit.platform.launcher)
}
