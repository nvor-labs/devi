import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** Coverage of a module's tests, without generated code and previews. */
internal fun Project.configureKover() {
    pluginManager.apply("org.jetbrains.kotlinx.kover")
    extensions.configure<KoverProjectExtension> {
        currentProject {
            instrumentation {
                // What the tests load but no report shows: Robolectric, the Android framework, AndroidX and the
                // generated R and BuildConfig classes.
                excludedClasses.addAll(
                    "org.robolectric.*",
                    "android.*",
                    "androidx.*",
                    "com.android.*",
                    "libcore.*",
                    "dalvik.*",
                    "*.R",
                    "*.R\$*",
                    "*.BuildConfig",
                )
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
