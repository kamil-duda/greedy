package org.kduda.greedy.app.runs

import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.testing.containers.SparkConnectContainer
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.test.context.DynamicPropertyRegistry
import java.time.Instant
import java.util.UUID

/** The settings of an app on this JVM's PostgreSQL and Spark Connect containers. */
object SparkStack {
	fun register(registry: DynamicPropertyRegistry) {
		TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		registry.add("greedy.spark.connect-url") { SparkConnectContainer.shared.connectUrl() }
	}

	/** A run that is not in the database, for a session of its own. */
	fun looseRun() =
		Run(
			RunId(-System.nanoTime()),
			UUID.randomUUID(),
			OwnerId(0),
			DatasetId(0),
			Mode.DECISION_TABLE,
			Heuristic.M,
			RunStatus.RUNNING,
			null,
			0,
			Instant.now(),
		)

	/** One value from [sql], run as the superuser. */
	fun single(sql: String): Long =
		TestStack.superuser().use { connection ->
			connection.createStatement().use { statement ->
				statement.executeQuery(sql).use {
					it.next()
					it.getLong(1)
				}
			}
		}

	/** Runs [sql] as the superuser. */
	fun execute(sql: String) {
		TestStack.superuser().use { connection -> connection.createStatement().use { it.execute(sql) } }
	}

	/** Waits until [condition] holds, at most [seconds]; says whether it did. */
	fun eventually(
		seconds: Int,
		condition: () -> Boolean,
	): Boolean {
		val end = System.nanoTime() + seconds * NANOS
		while (!condition()) {
			if (System.nanoTime() > end) return false
			Thread.sleep(PAUSE)
		}
		return true
	}

	private const val NANOS = 1_000_000_000L
	private const val PAUSE = 100L
}
