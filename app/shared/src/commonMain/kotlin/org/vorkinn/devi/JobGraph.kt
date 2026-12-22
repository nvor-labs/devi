package org.vorkinn.devi

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import org.vorkinn.devi.releases.Job
import org.vorkinn.devi.releases.RunState
import org.vorkinn.devi.releases.WorkflowRun

private val MIN_JOB_WIDTH = 100.dp
private val MAX_JOB_WIDTH = 200.dp
private val PASSING_WIDTH = 8.dp
private val SLOT_GAP = 8.dp
private val ROW_GAP = 24.dp
private val LINE_WIDTH = 1.5.dp

/** The [jobs] of [run] from top to bottom, with a line from each to those which need it. */
@Composable
internal fun JobGraph(run: WorkflowRun, jobs: List<Job>, now: Instant, modifier: Modifier = Modifier) {
    val rows = remember(jobs) { jobRows(jobs) }
    var lines by remember { mutableStateOf(emptyList<Line>()) }
    val colour = MaterialTheme.colorScheme.outline
    // Only a row of many jobs is wider than the screen.
    Layout(
        content = { rows.flatten().forEach { slot -> slot.job?.let { JobBox(jobs, it, run, now) } } },
        modifier =
            modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).drawBehind {
                lines.forEach { drawPath(it.path(), colour, style = Stroke(LINE_WIDTH.toPx())) }
            },
    ) { boxes, constraints ->
        layOut(rows, boxes, constraints.minWidth, onLinesChange = { lines = it })
    }
}

/** A line from the bottom of one slot to the top of another. */
private data class Line(val from: Offset, val to: Offset) {
    fun path() =
        Path().apply {
            val middle = (from.y + to.y) / 2
            moveTo(from.x, from.y)
            cubicTo(from.x, middle, to.x, middle, to.x, to.y)
        }
}

/** Where a slot is. Its line comes in at the [top] and goes on from the [bottom]. */
private class Placed(val box: Placeable?, val x: Int, val width: Int, val top: Int, val bottom: Int) {
    val middle
        get() = x + width / 2f
}

private fun MeasureScope.layOut(
    rows: List<List<JobSlot>>,
    boxes: List<Measurable>,
    minWidth: Int,
    onLinesChange: (List<Line>) -> Unit,
): MeasureResult {
    val gap = SLOT_GAP.roundToPx()
    val passing = PASSING_WIDTH.roundToPx()
    /** What a row's lines and gaps take. */
    fun List<JobSlot>.taken() = count { it.job == null } * passing + (size - 1) * gap
    fun List<JobSlot>.jobs() = count { it.job != null }

    val width = maxOf(minWidth, rows.maxOfOrNull { it.taken() + it.jobs() * MIN_JOB_WIDTH.roundToPx() } ?: 0)
    val left = boxes.iterator()
    var y = 0
    val placed = rows.map { row ->
        val jobWidth = ((width - row.taken()) / maxOf(1, row.jobs())).coerceAtMost(MAX_JOB_WIDTH.roundToPx())
        val measured = row.map { slot -> slot.job?.let { left.next().measure(Constraints.fixedWidth(jobWidth)) } }
        val height = measured.maxOf { it?.height ?: 0 }
        var x = (width - row.taken() - row.jobs() * jobWidth) / 2
        val slots = measured.map { box ->
            val slotWidth = box?.width ?: passing
            // A line which passes goes on to the bottom of the row.
            Placed(box, x, slotWidth, top = y, bottom = y + (box?.height ?: height)).also { x += slotWidth + gap }
        }
        y += height + ROW_GAP.roundToPx()
        slots
    }
    onLinesChange(lines(rows, placed))
    return layout(width, maxOf(0, y - ROW_GAP.roundToPx())) {
        placed.flatten().forEach { it.box?.place(it.x, it.top) }
    }
}

private fun lines(rows: List<List<JobSlot>>, placed: List<List<Placed>>): List<Line> =
    rows.indices.flatMap { row ->
        rows[row].zip(placed[row]).flatMap { (slot, to) ->
            val into =
                slot.from
                    .map { placed[row - 1][it] }
                    .map { from ->
                        Line(Offset(from.middle, from.bottom.toFloat()), Offset(to.middle, to.top.toFloat()))
                    }
            val through = Line(Offset(to.middle, to.top.toFloat()), Offset(to.middle, to.bottom.toFloat()))
            if (slot.job == null) into + through else into
        }
    }

/** The job in the list's [place]. */
@Composable
private fun JobBox(jobs: List<Job>, place: Int, run: WorkflowRun, now: Instant) {
    val job = jobs[place]
    val browser = LocalUriHandler.current
    val after = job.needs.joinToString { jobs[it].name }
    Surface(
        onClick = { browser.openUri(job.url ?: run.url) },
        // The lines don't say it to whoever has the screen read out.
        modifier = Modifier.semantics { if (after.isNotEmpty()) stateDescription = "After $after" },
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (job.state == RunState.FAILED) BAD_COLOR else MaterialTheme.colorScheme.outline),
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RunDot(job.state)
            Column {
                Text(
                    if (job.variants > 1) "${job.name} ×${job.variants}" else job.name,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    job.stateInWords(now),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}
