package org.kduda.greedy.app

import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test

class GreedyPropertiesTest {
	@Test
	fun `the database password is not printed with the settings`() {
		val printed = GreedyProperties(spark = GreedyProperties.Spark(jdbcPassword = "secret-value")).toString()

		printed shouldNotContain "secret-value"
		printed shouldContain "jdbcPassword=***"
		printed shouldContain "jdbcUser=greedy_spark"
	}

	@Test
	fun `nor is the first admin's`() {
		val printed = GreedyProperties(accounts = GreedyProperties.Accounts(adminPassword = "secret-value")).toString()

		printed shouldNotContain "secret-value"
		printed shouldContain "adminUsername=admin, adminPassword=***"
	}
}
