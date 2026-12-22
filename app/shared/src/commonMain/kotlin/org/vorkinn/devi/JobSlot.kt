package org.vorkinn.devi

import org.vorkinn.devi.releases.Job

/**
 * A place in a row of a graph of jobs.
 *
 * @param job the place in the list of the job which is here, or null if a line only passes on its way further down
 * @param from the places in the row above from which a line comes
 */
internal data class JobSlot(val job: Int?, val from: List<Int>)

/**
 * The rows to draw [jobs] in. Each is below all it needs, and every line goes from one row to the next: one which goes
 * further has a slot of its own in the rows between, so that it doesn't run behind another job.
 */
internal fun jobRows(jobs: List<Job>): List<List<JobSlot>> {
    val rowOf = mutableListOf<Int>()
    jobs.forEach { job -> rowOf += job.needs.maxOfOrNull { rowOf[it] + 1 } ?: 0 }
    // The last row to which a line goes from each job.
    val reach = jobs.indices.map { place -> jobs.indices.filter { place in jobs[it].needs }.maxOfOrNull { rowOf[it] } }

    val rows = mutableListOf<List<JobSlot>>()
    // Which job is in each place of the row above, or passes there.
    var above = emptyList<Int>()
    for (row in 0..(rowOf.maxOrNull() ?: return emptyList())) {
        val passing = above.filter { (reach[it] ?: 0) > row }
        val slots =
            passing.map { it to JobSlot(job = null, from = listOf(above.indexOf(it))) } +
                jobs.indices
                    .filter { rowOf[it] == row }
                    .map { place -> place to JobSlot(place, jobs[place].needs.map(above::indexOf).sorted()) }
        // Below what they come from, for fewer lines to cross. Otherwise as in the file.
        val inOrder =
            slots.sortedWith(compareBy({ (_, slot) -> slot.from.ifEmpty { listOf(0) }.average() }, { it.first }))
        rows += inOrder.map { it.second }
        above = inOrder.map { it.first }
    }
    return rows
}
