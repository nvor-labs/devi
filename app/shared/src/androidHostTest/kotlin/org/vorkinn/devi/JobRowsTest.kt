package org.vorkinn.devi

import kotlin.test.Test
import kotlin.test.assertEquals

class JobRowsTest {

    @Test
    fun `no jobs take no rows`() {
        assertEquals(emptyList(), jobRows(emptyList()))
    }

    @Test
    fun `puts jobs which need nothing of each other side by side`() {
        val jobs = listOf(job("a"), job("b"), job("c", needs = listOf(0, 1)))

        assertEquals(
            listOf(listOf(JobSlot(0, emptyList()), JobSlot(1, emptyList())), listOf(JobSlot(2, listOf(0, 1)))),
            jobRows(jobs),
        )
    }

    @Test
    fun `a line which goes past a row has a place of its own there`() {
        val jobs = listOf(job("a"), job("b", needs = listOf(0)), job("other"), job("last", needs = listOf(1, 2)))

        assertEquals(
            listOf(
                listOf(JobSlot(0, emptyList()), JobSlot(2, emptyList())),
                listOf(JobSlot(1, listOf(0)), JobSlot(null, listOf(1))),
                listOf(JobSlot(3, listOf(0, 1))),
            ),
            jobRows(jobs),
        )
    }

    @Test
    fun `puts a job below what it needs, so that lines don't cross`() {
        val jobs = listOf(job("left"), job("right"), job("a", needs = listOf(1)), job("b", needs = listOf(0)))

        assertEquals(listOf(JobSlot(3, listOf(0)), JobSlot(2, listOf(1))), jobRows(jobs)[1])
    }
}
