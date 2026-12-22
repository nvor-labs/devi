import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.CompileSdkSpec
import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

/** The SDK levels, JVM target and lint of the Android app and the multiplatform libraries. */
class AndroidCommonPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit =
        with(target) {
            val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
            fun version(name: String) = libs.findVersion(name).get().requiredVersion.toInt()

            val compileSdkLevel = version("android-compileSdk")
            val compileSdkMinorLevel = version("android-compileSdkMinor")
            val minSdkLevel = version("android-minSdk")
            val compileSdkVersion: CompileSdkSpec.() -> Unit = {
                version =
                    release(compileSdkLevel) {
                        minorApiLevel = compileSdkMinorLevel
                    }
            }

            // Robolectric only creates the Application for the tests which use it.
            tasks.withType<Test>().configureEach {
                systemProperty("robolectric.lazyApplication", "ON")
            }

            pluginManager.withPlugin("com.android.application") {
                extensions.configure<ApplicationExtension> {
                    compileSdk(compileSdkVersion)
                    defaultConfig.minSdk = minSdkLevel
                    compileOptions {
                        sourceCompatibility = JavaVersion.VERSION_11
                        targetCompatibility = JavaVersion.VERSION_11
                    }
                }
                tasks.withType<KotlinJvmCompile>().configureEach {
                    compilerOptions.jvmTarget.set(JvmTarget.JVM_11)
                }
            }

            pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
                // Without it, the Android Gradle plugin only lints the tests of a multiplatform library.
                pluginManager.apply("com.android.lint")
                extensions.configure<KotlinMultiplatformExtension> {
                    targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
                        compileSdk(compileSdkVersion)
                        minSdk = minSdkLevel
                        compilerOptions {
                            jvmTarget.set(JvmTarget.JVM_11)
                        }
                    }
                }
            }
        }
}
