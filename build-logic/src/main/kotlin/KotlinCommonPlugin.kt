import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

/** What every module's Kotlin compilations share. */
class KotlinCommonPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit =
        with(target) {
            pluginManager.apply("devi.formatting")
            // For buildHealth, which the root project runs.
            pluginManager.apply("com.autonomousapps.dependency-analysis")
            configureDetekt()
            configureKover()

            // Off unless asked for: ./gradlew <tasks> -PwarningsAsErrors=true
            val warningsAsErrors = providers.gradleProperty("warningsAsErrors").map(String::toBoolean).orElse(false)
            tasks.withType<KotlinCompilationTask<*>>().configureEach {
                compilerOptions.allWarningsAsErrors.set(warningsAsErrors)
            }
        }
}
