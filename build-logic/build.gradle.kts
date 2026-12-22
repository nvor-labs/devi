plugins {
    `kotlin-dsl`
}

// compileOnly: the root build.gradle.kts puts these plugins on the classpath.
dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.dependencyAnalysis.gradlePlugin)
    compileOnly(libs.detekt.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.kover.gradlePlugin)
    compileOnly(libs.spotless.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("formatting") {
            id = "devi.formatting"
            implementationClass = "FormattingPlugin"
        }
        register("kotlinCommon") {
            id = "devi.kotlin.common"
            implementationClass = "KotlinCommonPlugin"
        }
        register("androidCommon") {
            id = "devi.android.common"
            implementationClass = "AndroidCommonPlugin"
        }
    }
}
