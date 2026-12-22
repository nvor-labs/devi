package org.vorkinn.devi.releases

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VersionTest {

    private fun next(vararg tags: String, beta: Boolean = false) = nextVersions(tags.toList(), beta).map { it.tag }

    @Test
    fun `offers the next patch, minor and major version`() =
        assertEquals(
            listOf(
                NextVersion(VersionBump.PATCH, "v1.42.4"),
                NextVersion(VersionBump.MINOR, "v1.43.0"),
                NextVersion(VersionBump.MAJOR, "v2.0.0"),
            ),
            nextVersions(listOf("v1.42.3"), beta = false),
        )

    @Test
    fun `follows the highest version, whichever order the tags are in`() =
        assertEquals(listOf("v2.100.1", "v2.101.0", "v3.0.0"), next("v2.99.0", "v2.100.0", "v2.9.7"))

    @Test
    fun `tags which aren't versions don't count`() =
        assertEquals(listOf("v1.0.1", "v1.1.0", "v2.0.0"), next("beta", "flash-image", "v1.0.0", "v9.0", "v9.0.0-rc.1"))

    @Test fun `the first version follows v0_0_0`() = assertEquals(listOf("v0.0.1", "v0.1.0", "v1.0.0"), next())

    @Test fun `keeps to tags without a v`() = assertEquals(listOf("1.2.4", "1.3.0", "2.0.0"), next("1.2.3"))

    @Test
    fun `a project which releases betas gets betas`() =
        assertEquals(
            listOf("v1.8.1-beta", "v1.9.0-beta", "v2.0.0-beta"),
            next("v1.7.0", "v1.8.0-beta", beta = true),
        )

    @Test
    fun `a beta comes before its stable version, and after the betas before it`() {
        val tags = listOf("v1.8.0", "v1.8.0-beta.10", "v1.7.0", "v1.8.0-beta", "v1.8.0-beta.2")

        assertEquals(
            listOf("v1.7.0", "v1.8.0-beta", "v1.8.0-beta.2", "v1.8.0-beta.10", "v1.8.0"),
            tags.mapNotNull(Version::parse).sorted().map { it.tag },
        )
    }

    @Test
    fun `a beta becomes its stable version`() {
        assertEquals("v1.8.0", Version.parse("v1.8.0-beta.2")?.stable?.tag)
        assertEquals("v1.8.0", Version.parse("v1.8.0")?.stable?.tag)
    }

    @Test
    fun `follows the highest number there can be`() =
        assertEquals(listOf("v999999999.0.1", "v999999999.1.0", "v1000000000.0.0"), next("v999999999.0.0"))

    @Test fun `a number which is too long is no version`() = assertNull(Version.parse("v99999999999.0.0"))
}
