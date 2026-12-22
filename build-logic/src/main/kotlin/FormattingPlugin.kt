import com.diffplug.gradle.spotless.SpotlessExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType

/** Formats a project's Kotlin with ktfmt. On the root project, that includes build-logic. */
class FormattingPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit =
        with(target) {
            val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
            val ktfmtVersion = libs.findVersion("ktfmt").get().requiredVersion
            val buildLogic = if (this == rootProject) "build-logic/" else null

            pluginManager.apply("com.diffplug.spotless")
            extensions.configure<SpotlessExtension> {
                kotlin {
                    // Only source directories, so build/ output and the worktrees under .claude/ are never matched.
                    target(listOfNotNull("src/**/*.kt", buildLogic?.plus("src/**/*.kt")))
                    ktfmt(ktfmtVersion).kotlinlangStyle().configure { it.setMaxWidth(MAX_WIDTH) }
                    trimTrailingWhitespace()
                    endWithNewline()
                }
                kotlinGradle {
                    target(listOfNotNull("*.kts", buildLogic?.plus("*.kts")))
                    ktfmt(ktfmtVersion).kotlinlangStyle().configure { it.setMaxWidth(MAX_WIDTH) }
                    trimTrailingWhitespace()
                    endWithNewline()
                }
            }
        }

    private companion object {
        // The same as max_line_length in .editorconfig, which ktfmt doesn't read.
        const val MAX_WIDTH = 120
    }
}
