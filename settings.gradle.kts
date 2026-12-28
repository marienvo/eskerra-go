pluginManagement {
    // AGP 8.7.3 has an R8 built in that cannot read Kotlin 2.4 metadata; Kotlin 2.4 needs R8 9.1.29
    // or newer. Loaded here, this R8 takes precedence over the built-in one. Remove it once AGP
    // brings such an R8 itself. The version catalog is not available in this block.
    buildscript {
        repositories {
            google()
        }
        dependencies {
            classpath("com.android.tools:r8:9.1.57")
        }
    }
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "eskerra-go"
include(":app")
