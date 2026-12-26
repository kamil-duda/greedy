package org.kduda.greedy.testing.containers

import org.testcontainers.containers.Network
import org.testcontainers.postgresql.PostgreSQLContainer
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

/**
 * The database side of the app's integration tests: one PostgreSQL container per JVM, started on first use, on a
 * network of its own where containers such as a Spark Connect server reach it as `postgres` (the address the app gives
 * Spark's executors). The app migrates as the container's superuser, as the local stack migrates as its superuser
 * `greedy`, and works as its own role `greedy_app`; the migrations give `greedy_app` and `greedy_spark` the passwords
 * below. Testcontainers removes the container and the network when the JVM exits.
 */
object TestStack {
	/** The network the PostgreSQL container is on. */
	val network: Network by lazy { Network.newNetwork() }

	/** PostgreSQL 18.6, the local stack's version, as `postgres` on [network]. */
	val postgres: PostgreSQLContainer by lazy {
		PostgreSQLContainer("postgres:18.7")
			.withNetwork(network)
			.withNetworkAliases(POSTGRES_ALIAS)
			.apply { start() }
	}

	/** The password of `greedy_app` in this JVM's database. */
	val APP_PASSWORD: String = password()

	/** The password of `greedy_spark` in this JVM's database. */
	val SPARK_PASSWORD: String = password()

	/**
	 * The app's database settings against [postgres]: the datasource as `greedy_app`, the migrations as the superuser
	 * with both roles' passwords, and the JDBC URL Spark's executors use on [network].
	 */
	fun appProperties(): Map<String, String> =
		mapOf(
			"spring.datasource.url" to postgres.jdbcUrl,
			"spring.datasource.username" to "greedy_app",
			"spring.datasource.password" to APP_PASSWORD,
			"spring.flyway.url" to postgres.jdbcUrl,
			"spring.flyway.user" to postgres.username,
			"spring.flyway.password" to postgres.password,
			"spring.flyway.placeholders.appPassword" to APP_PASSWORD,
			"spring.flyway.placeholders.sparkPassword" to SPARK_PASSWORD,
			"greedy.spark.jdbc-url" to "jdbc:postgresql://$POSTGRES_ALIAS:5432/${postgres.databaseName}",
			"greedy.spark.jdbc-password" to SPARK_PASSWORD,
			// Spring keeps the contexts of earlier tests, and each has a pool: an idle one holds a single connection
			"spring.datasource.hikari.minimum-idle" to "1",
			// The contexts of several tests share the database, but not the directory of the uploads
			"greedy.storage.recheck" to "PT24H",
			// nor who starts their searches: a test that wants the queue at work gives it places
			"greedy.searches.recheck" to "PT24H",
			"greedy.searches.at-once" to "0",
		)

	/** A connection as the container's superuser, to look at what the app wrote. */
	fun superuser(): Connection = DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password)

	private const val POSTGRES_ALIAS = "postgres"

	/** 32 hex digits: random, and inside the `[A-Za-z0-9]{16,}` the migrations accept. */
	private fun password(): String = UUID.randomUUID().toString().replace("-", "")
}
