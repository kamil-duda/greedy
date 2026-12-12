package org.kduda.greedy.app

import org.flywaydb.core.api.configuration.FluentConfiguration
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer
import org.springframework.stereotype.Component

/**
 * Checks the runtime roles' passwords before Flyway runs: `afterMigrate.sql` puts them into SQL text as placeholders,
 * so a password is only accepted as 16 or more letters and digits (what `make-env.sh` generates). A rejected password
 * stops the startup with the property's name, never its value.
 */
@Component
class DatabasePasswords : FlywayConfigurationCustomizer {
	override fun customize(configuration: FluentConfiguration) {
		check(configuration.placeholders)
	}

	companion object {
		/** Placeholder name to the environment variable that sets it (`application.yml`). */
		private val PASSWORDS =
			mapOf("appPassword" to "GREEDY_APP_DB_PASSWORD", "sparkPassword" to "GREEDY_SPARK_DB_PASSWORD")
		private val ACCEPTED = Regex("[A-Za-z0-9]{16,}")

		/** Throws, naming the first placeholder that is missing or not 16 or more letters and digits. */
		fun check(placeholders: Map<String, String>) {
			for ((name, variable) in PASSWORDS) {
				require(placeholders[name]?.matches(ACCEPTED) == true) {
					"spring.flyway.placeholders.$name ($variable) must be 16 or more letters and digits"
				}
			}
		}
	}
}
