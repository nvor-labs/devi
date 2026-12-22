import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** Coverage of a module's tests, without generated code and previews. */
internal fun Project.configureKover() {
    pluginManager.apply("org.jetbrains.kotlinx.kover")
    extensions.configure<KoverProjectExtension> {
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
