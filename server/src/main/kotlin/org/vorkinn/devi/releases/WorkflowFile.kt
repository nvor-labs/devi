package org.vorkinn.devi.releases

import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings
import org.snakeyaml.engine.v2.exceptions.YamlEngineException

/** The comment line which has the GitHub dashboard, and so Devi, show a workflow's runs. */
private val RELEASE_MARK =
    Regex("""^[ \t]*#[ \t]*dashboard:[ \t]*release[ \t]*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

private val RELEASE_NAMES = listOf("release", "promote", "deploy")

private const val PROMOTE_FILE = "promote.yml"

/** What a project's Promote workflow calls the version to promote, if that's a beta to make a stable release of. */
private const val BETA_INPUT = "beta"
/** What it calls the version otherwise. */
private const val TAG_INPUT = "tag"

/** What a file in .github/workflows says of its workflow. */
class WorkflowFile(
    /** The file's own name, such as `release.yml`, by which GitHub's API knows the workflow too. */
    val file: String,
    val name: String,
    /** Whether it says that it's a release workflow. */
    val marked: Boolean,
    /** Whether publishing a release starts it, be it by the release or by its tag. */
    val startedByRelease: Boolean,
    /** What a run by hand asks for. */
    val inputs: Set<String>,
    /** Whether a job waits for the reviewers of an environment which is there for that, such as `approve-prod`. */
    val needsApproval: Boolean,
)

/** The workflow which puts a release in production. */
class PromoteWorkflow(val file: WorkflowFile, val input: String) {
    /** Whether the project releases betas, and a promotion makes the stable release of one. */
    val takesBetas
        get() = input == BETA_INPUT
}

/** Reads the workflow in [text]. If it isn't one, only its mark counts. */
fun parseWorkflowFile(file: String, text: String): WorkflowFile {
    val workflow = parseYaml(text) as? Map<*, *>
    // A trigger can be a name, a list of them, or have settings.
    val triggers =
        when (val on = workflow?.get("on")) {
            is Map<*, *> -> on
            is List<*> -> on.associateWith { null }
            else -> mapOf(on to null)
        }
    val jobs = (workflow?.get("jobs") as? Map<*, *>).orEmpty().values
    return WorkflowFile(
        file = file,
        name = workflow?.get("name") as? String ?: file,
        marked = RELEASE_MARK.containsMatchIn(text),
        startedByRelease = "release" in triggers || (triggers["push"] as? Map<*, *>)?.get("tags") != null,
        inputs = triggers.map("workflow_dispatch").map("inputs").keys.mapTo(mutableSetOf()) { "$it" },
        needsApproval = jobs.any { environment(it)?.startsWith("approve") == true },
    )
}

/**
 * Those whose runs are releases: the marked ones or, if a repository marks none, those whose name says so. The GitHub
 * dashboard goes by the same.
 */
fun List<WorkflowFile>.releaseWorkflows(): List<WorkflowFile> = filter {
    it.marked
}
    .ifEmpty { filter { file -> RELEASE_NAMES.any { file.name.contains(it, ignoreCase = true) } } }

/** The one among them which promotes, or null if there's none which can be told what to promote. */
fun List<WorkflowFile>.promoteWorkflow(): PromoteWorkflow? {
    val file = find { it.file == PROMOTE_FILE }
    val input = listOf(BETA_INPUT, TAG_INPUT).find { it in file?.inputs.orEmpty() }
    return if (file == null || input == null) null else PromoteWorkflow(file, input)
}

/** YAML 1.2, as GitHub reads it, in which `on` is a word and not a boolean. Null if [text] isn't that. */
internal fun parseYaml(text: String): Any? =
    try {
        Load(LoadSettings.builder().build()).loadFromString(text)
    } catch (ignored: YamlEngineException) {
        null
    }

internal fun Map<*, *>.map(key: String) = (get(key) as? Map<*, *>).orEmpty()

private fun environment(job: Any?): String? {
    val environment = (job as? Map<*, *>)?.get("environment")
    return (environment as? Map<*, *>)?.get("name") as? String ?: environment as? String
}
