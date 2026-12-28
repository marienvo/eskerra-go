buildscript {
    dependencies {
        // Raise vulnerable transitive dependencies of the Gradle plugins (see libs.versions.toml).
        libs.bundles.tooling.boms.get().forEach { classpath(platform(it)) }
        constraints {
            libs.bundles.tooling.constraints.get().forEach { classpath(it) }
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.sentry.android) apply false
}
