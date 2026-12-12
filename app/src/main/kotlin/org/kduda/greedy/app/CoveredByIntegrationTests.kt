package org.kduda.greedy.app

/**
 * Marks a class that only talks to PostgreSQL or Spark: the `*IT` classes cover it, and Kover's unit-test coverage
 * leaves it out (`app/build.gradle.kts`). Not for classes with logic of their own.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class CoveredByIntegrationTests
