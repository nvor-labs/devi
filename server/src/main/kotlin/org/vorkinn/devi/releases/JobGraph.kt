package org.vorkinn.devi.releases

import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** GitHub allows fewer workflows to call each other in a row. */
private const val MAX_DEPTH = 10

/** What GitHub puts between the names of a job which calls a workflow and of a job in there. */
private const val SEPARATOR = " / "

private val EXPRESSION = Regex("""\$\{\{.*?\}\}""")

/** Whatever an expression can come to, without going on into the name of a job in a called workflow. */
private const val ANYTHING = "(?:(?!$SEPARATOR).)*"

/** One job of a run, or one variant of it, as GitHub's API lists it. It doesn't list those which can't start yet. */
@Serializable
class GitHubJob(
    val name: String,
    @SerialName("html_url") val url: String? = null,
    val status: String,
    val conclusion: String? = null,
    /** GitHub has one for a job which has yet to start too. */
    @SerialName("started_at") val startedAt: Instant? = null,
    @SerialName("completed_at") val completedAt: Instant? = null,
) {
    val isFinished
        get() = status == "completed"

    val hasStarted
        get() = status == "in_progress" || isFinished && conclusion != "skipped"
}

/** What a workflow's file says of a job. */
class WorkflowJob(
    val id: String,
    /** Null if it has none of its own. It can have expressions in it. */
    val name: String?,
    val needs: List<String>,
    /** The workflow which it calls, if it does. */
    val uses: String?,
    val hasVariants: Boolean,
)

/** The jobs in a workflow's file. None if [text] isn't one. */
fun parseWorkflowJobs(text: String): List<WorkflowJob> =
    (parseYaml(text) as? Map<*, *>).orEmpty().map("jobs").map { (id, job) ->
        val settings = (job as? Map<*, *>).orEmpty()
        WorkflowJob(
            id = "$id",
            name = settings["name"]?.toString(),
            needs =
                when (val needs = settings["needs"]) {
                    is List<*> -> needs.map { "$it" }
                    null -> emptyList()
                    else -> listOf("$needs")
                },
            uses = settings["uses"] as? String,
            hasVariants = "matrix" in settings.map("strategy"),
        )
    }

/**
 * The jobs of [run] with what each of them needs, all of which come before it.
 *
 * @param listed those which GitHub lists
 * @param workflows the jobs in the run's own workflow file and in those it calls, by the files' names. Without them
 *   there is no telling what a job needs.
 */
fun jobGraph(run: Run, listed: List<GitHubJob>, workflows: Map<String, List<WorkflowJob>>): List<Job> {
    val planned = Plan(listed.map { it.name }, workflows).of(run.file)
    val found = listed.groupBy { job ->
        // The one which says the most, as `build (arm)` can be of `build (${{ matrix.arch }})` too.
        planned.filter { it.pattern.matches(job.name) }.maxByOrNull { it.certainty }
    }
    val known = planned.map { it.toJob(found[it].orEmpty(), run) }
    val unknown = found[null].orEmpty().map { jobOf(it.name, listOf(it), emptyList(), run) }
    return (known + unknown).inOrder()
}

/** A job which the workflow's file says there will be. */
private class PlannedJob(
    val pattern: Regex,
    /** How much of the name is certain. */
    val certainty: Int,
    /** What to call it if GitHub doesn't say. */
    val name: String,
) {
    /** The places of the jobs it needs. */
    val needs = mutableSetOf<Int>()

    fun toJob(found: List<GitHubJob>, run: Run): Job {
        // A skipped job's variants aren't worked out, so its name is still the one in the file.
        val name = found.singleOrNull()?.name?.takeUnless { EXPRESSION.containsMatchIn(it) } ?: name
        return jobOf(name, found, needs.toList(), run)
    }
}

/** Works out which jobs there will be, in the order of the files. */
private class Plan(private val listed: List<String>, private val workflows: Map<String, List<WorkflowJob>>) {
    /** The places of the jobs of a workflow, or of a job which calls one, which start it and which end it. */
    private class Ends(val first: List<Int>, val last: List<Int>)

    private val jobs = mutableListOf<PlannedJob>()

    fun of(file: String): List<PlannedJob> {
        add(workflows[file].orEmpty(), callers = emptyList())
        return jobs
    }

    /** @param callers the jobs through which the workflow with these [added] is called */
    private fun add(added: List<WorkflowJob>, callers: List<WorkflowJob>): Ends {
        val ends = added.associate { it.id to add(it, callers) }
        added.forEach { job ->
            val needed = job.needs.flatMap { ends[it]?.last.orEmpty() }
            ends.getValue(job.id).first.forEach { jobs[it].needs += needed }
        }
        val needed = added.flatMap { it.needs }
        return Ends(
            first = added.filter { it.needs.isEmpty() }.flatMap { ends.getValue(it.id).first },
            last = added.filter { it.id !in needed }.flatMap { ends.getValue(it.id).last },
        )
    }

    private fun add(job: WorkflowJob, callers: List<WorkflowJob>): Ends {
        val path = callers + job
        val planned =
            PlannedJob(
                pattern = Regex(path.joinToString(SEPARATOR) { it.pattern() }),
                certainty = path.sumOf { (it.name ?: it.id).replace(EXPRESSION, "").length },
                name = path.joinToString(SEPARATOR) { it.nameInFile() },
            )
        val called = job.uses?.let(::calledFile)?.let { workflows[it] }.orEmpty()
        // If it's skipped, GitHub lists the job itself and none of those it would have called.
        if (called.isNotEmpty() && callers.size < MAX_DEPTH && listed.none(planned.pattern::matches)) {
            return add(called, path)
        }
        jobs += planned
        return listOf(jobs.lastIndex).let { Ends(it, it) }
    }
}

/** The file of the workflow which a job [uses], or null if it's in another repository. */
fun calledFile(uses: String): String? = uses.takeIf { it.startsWith("./") }?.substringAfterLast('/')

private fun WorkflowJob.nameInFile() = name?.takeUnless { EXPRESSION.containsMatchIn(it) } ?: id

/** What GitHub calls it, as a regular expression. */
private fun WorkflowJob.pattern(): String {
    val name = name ?: id
    val certain = name.split(EXPRESSION).joinToString(ANYTHING) { Regex.escape(it) }
    // GitHub says which variant it is, unless the name does.
    return if (hasVariants && !EXPRESSION.containsMatchIn(name)) "$certain(?: \\($ANYTHING\\))?" else certain
}

/** @param listed its variants, or just itself. None if GitHub doesn't list it. */
private fun jobOf(name: String, listed: List<GitHubJob>, needs: List<Int>, run: Run): Job {
    val state = stateOf(listed, run)
    val started = listed.filter { it.hasStarted }
    return Job(
        name = name,
        state = state,
        needs = needs,
        url =
            if (state == RunState.WAITING_FOR_APPROVAL) null
            else (listed.find { it.state(run) == state } ?: listed.firstOrNull())?.url,
        startedAt = started.mapNotNull { it.startedAt }.minOrNull(),
        finishedAt = started.mapNotNull { it.completedAt }.maxOrNull().takeIf { listed.all { it.isFinished } },
        variants = maxOf(1, listed.size),
        finishedVariants = listed.count { it.isFinished },
    )
}

/** What matters most of the [variants], or null if there are none yet. */
private fun stateOf(variants: List<GitHubJob>, run: Run): RunState? {
    val states = variants.map { it.state(run) }
    return when {
        // What GitHub still doesn't list once the run has finished never will be.
        states.isEmpty() -> RunState.SKIPPED.takeIf { run.isFinished }
        RunState.QUEUED in states && variants.any { it.isFinished } && RunState.FAILED !in states -> RunState.RUNNING
        else -> IMPORTANCE.first { it in states }
    }
}

private val IMPORTANCE =
    listOf(
        RunState.FAILED,
        RunState.WAITING_FOR_APPROVAL,
        RunState.RUNNING,
        RunState.QUEUED,
        RunState.CANCELLED,
        RunState.PASSED,
        RunState.SKIPPED,
    )

private fun GitHubJob.state(run: Run) =
    when {
        isFinished -> endState(conclusion)
        status == "in_progress" -> RunState.RUNNING
        // An environment can also have it wait for a while, which nobody can do anything about.
        status == "waiting" && run.shown.state == RunState.WAITING_FOR_APPROVAL -> RunState.WAITING_FOR_APPROVAL
        else -> RunState.QUEUED
    }

/** Puts each job after those it needs, and leaves out what it needs by way of another anyway. */
private fun List<Job>.inOrder(): List<Job> {
    val order = mutableListOf<Int>()
    while (order.size < size) {
        val left = indices - order.toSet()
        // GitHub takes no workflow whose jobs need each other in a circle, so there is always one.
        order += left.filter { job -> this[job].needs.all { it in order } }.ifEmpty { left }
    }
    val before = mutableMapOf<Int, Set<Int>>()
    return order.map { job ->
        val needs = this[job].needs
        before[job] = needs.flatMapTo(needs.toMutableSet()) { before[it].orEmpty() }
        val direct = needs.filter { need -> needs.none { need in before[it].orEmpty() } }
        this[job].copy(needs = direct.map(order::indexOf).filter { it < order.indexOf(job) }.sorted())
    }
}
