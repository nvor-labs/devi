plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    id("devi.kotlin.common")
    id("devi.android.common")
    alias(libs.plugins.googleServices)
}

dependencies {
    implementation(project(":app:shared"))

    implementation(libs.androidx.activity.compose)

    implementation(libs.appauth)

    implementation(libs.firebase.messaging)

    implementation(libs.compose.uiToolingPreview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.uiTooling)

    testImplementation(libs.kotlin.testJunit)
    testImplementation(libs.robolectric)
}

android {
    namespace = "org.vorkinn.devi"
    defaultConfig {
        applicationId = "org.vorkinn.devi"
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
        manifestPlaceholders["appAuthRedirectScheme"] = "org.vorkinn.devi"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    buildFeatures {
        compose = true
    }
    lint {
        // Lints :app:shared and :core along with the app.
        checkDependencies = true
        // detekt covers the tests.
        ignoreTestSources = true
        sarifReport = true
        abortOnError = true
        warningsAsErrors = false
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}
