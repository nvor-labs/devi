plugins {
    alias(libs.plugins.googleServices) apply false
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.ktor) apply false
    alias(libs.plugins.kover)
    alias(libs.plugins.dependencyAnalysis)
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.detekt) apply false
    id("devi.formatting")
}

repositories {
    mavenCentral() // Spotless downloads ktfmt from here.
}

// ./gradlew koverHtmlReport reports on the tests of all four modules together.
dependencies {
    kover(project(":app:androidApp"))
    kover(project(":app:shared"))
    kover(project(":core"))
    kover(project(":server"))
}

// The same exclusions as each module's, in build-logic's Kover.kt.
kover {
    reports {
        filters {
            excludes {
                classes("org.vorkinn.devi.github.graphql.*", "*.generated.resources.*", "*.BuildConfig", "*Preview*")
                annotatedBy("*Preview")
            }
        }
    }
}
