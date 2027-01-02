import java.io.File
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.sentry.android)
}

// Reads a single key from local.properties as a tracked ValueSource so that
// changes to the file invalidate the configuration cache entry.
abstract class LocalPropertySource : ValueSource<String, LocalPropertySource.Params> {
    interface Params : ValueSourceParameters {
        val file: RegularFileProperty
        val key: Property<String>
    }

    override fun obtain(): String? {
        val f = parameters.file.asFile.get()
        if (!f.isFile) return null
        return Properties()
            .apply { f.inputStream().use { load(it) } }
            .getProperty(parameters.key.get())
    }
}

fun localProperty(name: String): Provider<String> = providers.of(LocalPropertySource::class.java) {
    parameters.file.set(rootProject.layout.projectDirectory.file("local.properties"))
    parameters.key.set(name)
}

/**
 * Reads an external release signing properties file (outside the repo, shared across worktrees)
 * as a tracked ValueSource so Gradle configuration caching remains sound.
 */
abstract class ExternalPropertiesSource :
    ValueSource<Map<String, String>, ExternalPropertiesSource.Params> {
    interface Params : ValueSourceParameters {
        val filePath: Property<String>
    }

    override fun obtain(): Map<String, String> {
        val path = parameters.filePath.orNull?.takeIf { it.isNotBlank() } ?: return emptyMap()
        val f = File(path)
        if (!f.isFile) return emptyMap()
        val props = Properties()
        f.inputStream().use { props.load(it) }
        return props.stringPropertyNames().associateWith { key -> props.getProperty(key) }
    }
}

fun defaultReleaseSigningConfigPath(): String {
    val xdg = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
    val base = xdg ?: "${System.getProperty("user.home")}/.config"
    return "$base/eskerra-go/signing/signing.properties"
}

val isCiBuild = providers.environmentVariable("CI")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)
val releaseSigningConfigPath = providers.gradleProperty("eskerraReleaseSigningConfig")
    .orElse(providers.environmentVariable("ESKERRA_RELEASE_SIGNING_CONFIG"))
    .orElse(defaultReleaseSigningConfigPath())
val releaseSigningProps = providers.of(ExternalPropertiesSource::class.java) {
    parameters.filePath.set(releaseSigningConfigPath)
}

fun stringBuildConfigField(value: String): String =
    "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

val sentryDsn = providers.environmentVariable("SENTRY_DSN")
    .orElse(providers.gradleProperty("sentry.dsn"))
    .orElse(localProperty("sentry.dsn"))
    .orElse("")
val sentryAuthToken = providers.environmentVariable("SENTRY_AUTH_TOKEN")
    .orElse(providers.gradleProperty("sentry.auth.token"))
    .orElse("")
val labKeystore = providers.gradleProperty("eskerraLabKeystore")
val labTest = providers.gradleProperty("eskerraLabTest").isPresent
val shouldUploadSentryMappings = sentryAuthToken.get().isNotBlank()

android {
    namespace = "com.eskerra.go"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.eskerra.go"
        minSdk = 26
        targetSdk = 35
        versionCode = 79
        versionName = "0.78.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SENTRY_DSN", stringBuildConfigField(sentryDsn.get()))
    }

    if (labKeystore.isPresent) {
        signingConfigs.create("eskerraLab") {
            storeFile = file(labKeystore.get())
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    val releaseSigning = if (!labKeystore.isPresent && !isCiBuild.get()) {
        releaseSigningProps.get().takeIf {
            !it["storeFile"].isNullOrBlank() &&
                !it["storePassword"].isNullOrBlank() &&
                !it["keyAlias"].isNullOrBlank() &&
                !it["keyPassword"].isNullOrBlank() &&
                file(it.getValue("storeFile")).isFile
        }
    } else {
        null
    }

    if (releaseSigning != null) {
        signingConfigs.create("eskerraRelease") {
            storeFile = file(releaseSigning.getValue("storeFile"))
            storePassword = releaseSigning.getValue("storePassword")
            keyAlias = releaseSigning.getValue("keyAlias")
            keyPassword = releaseSigning.getValue("keyPassword")
        }
    }

    buildTypes {
        if (labKeystore.isPresent) {
            debug {
                applicationIdSuffix = if (labTest) ".lab.testbed" else ".lab"
                signingConfig = signingConfigs.getByName("eskerraLab")
                buildConfigField("String", "SENTRY_DSN", "\"\"")
            }
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (releaseSigning != null) {
                signingConfig = signingConfigs.getByName("eskerraRelease")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("profile") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        htmlReport = true
        xmlReport = true
    }

    packaging {
        resources {
            // JGit bundles service descriptors and metadata that collide when merged.
            excludes += "META-INF/DEPENDENCIES"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/*.txt"
            excludes += "META-INF/jgit-*"
            excludes += "META-INF/NOTICE"
            excludes += "META-INF/LICENSE"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

sentry {
    org.set("personal-133")
    projectName.set("eskerra-go")
    url.set("https://sentry.io/")
    authToken.set(sentryAuthToken)
    includeProguardMapping.set(shouldUploadSentryMappings)
    autoUploadProguardMapping.set(shouldUploadSentryMappings)
    ignoredBuildTypes.set(setOf("debug"))
    tracingInstrumentation {
        enabled.set(false)
    }
}

ktlint {
    android.set(true)
    additionalEditorconfig.set(
        mapOf(
            "ktlint_code_style" to "android_studio",
            "ktlint_function_naming_ignore_when_annotated_with" to "Composable"
        )
    )
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.snakeyaml)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.jgit)
    implementation(libs.okhttp)

    // Compose markdown renderer (Phase 3+)
    implementation(libs.markdown.renderer.core)
    implementation(libs.markdown.renderer.m3)

    // Image loading for vault attachments (Phase 5+)
    implementation(libs.coil.compose)

    // Date/time for relative labels, reminder-pill tone, Today Hub week math (Phase 2+)
    implementation(libs.kotlinx.datetime)

    // Bundled SQLite includes FTS5; stock Android SQLite often omits the fts5 module.
    implementation(libs.androidx.sqlite)
    implementation(libs.androidx.sqlite.bundled)
    implementation(libs.sentry.android)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.archunit.junit4)
    testImplementation(libs.androidx.work.testing)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    // The ktlint CLI asks for a vulnerable logback. Classic and core must stay on one version.
    constraints {
        ktlint(libs.tooling.logback.classic)
        ktlint(libs.tooling.logback.core)
    }
}

// AGP resolves its device test runner in the app project, so the plugin constraints in the root
// build file do not reach it. These configurations are never packaged into the app.
configurations
    .matching { it.name.startsWith("_internal-unified-test-platform") }
    .configureEach {
        val configurationName = name
        libs.bundles.tooling.boms.get().forEach {
            project.dependencies.add(configurationName, project.dependencies.platform(it))
        }
        libs.bundles.tooling.constraints.get().forEach {
            project.dependencies.constraints.add(configurationName, it)
        }
    }
