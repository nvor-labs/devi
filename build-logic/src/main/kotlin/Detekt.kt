import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType

/** Static analysis of every source set, with the Compose rules for the modules that use Compose. */
internal fun Project.configureDetekt() {
    pluginManager.apply("dev.detekt")
    extensions.configure<DetektExtension> {
        buildUponDefaultConfig.set(true)
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        // All of src, as the default leaves out the multiplatform source sets. Generated code is under build/.
        source.setFrom("src")
        basePath.set(rootProject.layout.projectDirectory)
    }
    tasks.withType<Detekt>().configureEach {
        reports {
            html.required.set(true)
            sarif.required.set(true)
        }
    }
    pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") {
        val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
        dependencies { add("detektPlugins", libs.findLibrary("compose-rules-detekt").get()) }
    }
}
