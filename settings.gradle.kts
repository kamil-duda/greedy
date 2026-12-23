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
		// Tailwind's standalone program and daisyUI, files of GitHub releases. Gradle keeps them like any dependency;
		// what they are is checked before use (TailwindBuild).
		exclusiveContent {
			forRepository {
				ivy("https://github.com") {
					patternLayout { artifact("[organisation]/[module]/releases/download/v[revision]/[classifier]") }
					metadataSources { artifact() }
				}
			}
			filter {
				includeModule("tailwindlabs", "tailwindcss")
				includeModule("saadeghi", "daisyui")
			}
		}
	}
}

rootProject.name = "greedy"

include("spark-rules", "test-support", "app")
