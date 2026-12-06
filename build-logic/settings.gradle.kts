plugins {
	// `make deps-updates` for build-logic's own dependencies, the Gradle plugins the modules use (version as in
	// ../settings.gradle.kts)
	id("io.github.ben-manes.versions") version "0.67.0"
}

dependencyResolutionManagement {
	repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
	repositories {
		mavenCentral()
		// The scalafix plugin is published to the Gradle plugin portal only, not to Maven Central
		gradlePluginPortal {
			content {
				includeGroup("io.github.cosmicsilence")
			}
		}
	}
	versionCatalogs {
		create("libs") {
			from(files("../gradle/libs.versions.toml"))
		}
	}
}

rootProject.name = "build-logic"
