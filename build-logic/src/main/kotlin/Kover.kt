import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** Coverage of a module's tests, without generated code and previews. */
internal fun Project.configureKover() {
    pluginManager.apply("org.jetbrains.kotlinx.kover")
    extensions.configure<KoverProjectExtension> {
        currentProject {
            instrumentation {
                // Robolectric and the rest of the Android framework it loads, which no report shows. Kover already
                // leaves out android.* and com.android.* itself.
                excludedClasses.addAll("org.robolectric.*", "libcore.*", "dalvik.*")
            }
        }
        reports {
            filters {
                excludes {
                    classes(
                        // Apollo's models and adapters.
                        "org.vorkinn.devi.github.graphql.*",
                        // Compose resources.
                        "*.generated.resources.*",
                        "*.BuildConfig",
                        "*Preview*",
                    )
                    annotatedBy("*Preview")
                }
            }
        }
    }
}
