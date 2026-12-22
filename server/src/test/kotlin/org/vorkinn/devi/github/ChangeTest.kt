package org.vorkinn.devi.github

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChangeTest {

    private val url = "https://github.com/nvor-labs/devi/pull/7"
    private val change = Change.One("nvor-labs", "devi", 7)

    @Test
    fun `a pull request's URL says which to fetch`() {
        assertEquals(change, Change.One.of(url))
    }

    @Test
    fun `any other URL says nothing`() {
        listOf(
                "https://example.com/1",
                "https://github.com/nvor-labs/devi/issues/7",
                "https://github.com/nvor-labs/devi/pull/7/files",
                "https://github.com/nvor-labs/devi/pull/x",
                "https://github.com/nvor-labs/devi/pull/99999999999",
            )
            .forEach { assertNull(Change.One.of(it), it) }
    }

    @Test
    fun `a pull request is at its URL however that's capitalised, and at no other`() {
        assertTrue(change.isAt(url))
        assertTrue(change.isAt("https://github.com/NVOR-Labs/Devi/pull/7"))
        assertFalse(change.isAt("https://github.com/nvor-labs/devi/pull/71"))
        assertFalse(change.isAt("https://github.com/nvor-labs/other/pull/7"))
    }
}
