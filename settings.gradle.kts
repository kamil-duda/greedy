pluginManagement {
	// Convention plugins (greedy.kotlin, greedy.scala) and the third-party Gradle plugins they bring
	includeBuild("build-logic")
}

plugins {
	// `make deps-updates`: the dependencyUpdates report over every project. A settings plugins block cannot read the
	// version catalog, so the version is written here and in build-logic/settings.gradle.kts.
	id("io.github.ben-manes.versions") version "0.67.0"
}

dependencyResolutionManagement {
	repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
	repositories {
		mavenCentral()
	}
}

rootProject.name = "greedy"

include("spark-rules", "test-support", "app")
