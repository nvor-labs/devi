plugins {
    `kotlin-dsl`
}

// compileOnly: the root build.gradle.kts puts these plugins on the classpath.
dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
}

gradlePlugin {
    plugins {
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
