package org.vorkinn.devi.notifications

import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking

class InstallationsTest {

    private val directory = createTempDirectory()
    private val file = directory.resolve("installations.json")

    @Test
    fun `registrations survive a restart, each once`() = runBlocking {
        Installations(file).apply {
            register("first")
            register("second")
            register("first")
        }

        assertEquals(setOf("first", "second"), Installations(file).all())
    }

    @Test
    fun `a removed installation stays removed`() = runBlocking {
        Installations(file).apply {
            register("first")
            register("second")
            remove("first")
        }

        assertEquals(setOf("second"), Installations(file).all())
    }

    @Test
    fun `blank and oversized ids are refused`() = runBlocking {
        val installations = Installations(file)

        assertFailsWith<IllegalArgumentException> { installations.register(" ") }
        assertFailsWith<IllegalArgumentException> { installations.register("a".repeat(513)) }
        assertEquals(emptySet(), installations.all())
    }

    @Test
    fun `the oldest registration makes way once there are too many`() = runBlocking {
        val installations = Installations(file)

        repeat(101) { installations.register("id-$it") }

        assertEquals((1..100).map { "id-$it" }.toSet(), installations.all())
    }

    @Test
    fun `a file which can't be written still registers until the restart`() = runBlocking {
        val installations = Installations(directory.resolve("missing/installations.json"))
        Files.writeString(directory.resolve("missing"), "a file where the directory should be")

        installations.register("first")

        assertEquals(setOf("first"), installations.all())
    }

    @Test
    fun `an unreadable file starts an empty list`() {
        file.writeText("not json")

        assertEquals(emptySet(), Installations(file).all())
    }
}
