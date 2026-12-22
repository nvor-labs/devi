package org.vorkinn.devi.notifications

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText

private const val MAX_ID_LENGTH = 512

/** Far more than one person's devices, and reinstalling the app leaves an old ID behind. */
private const val MAX_INSTALLATIONS = 100

/**
 * The Firebase installation IDs of the apps to notify, kept in [file] so that they survive a deploy. Without one, as
 * when running locally, they're only held in memory.
 */
class Installations(private val file: Path?) {
    private val log = LoggerFactory.getLogger(Installations::class.java)
    private val mutex = Mutex()

    /** Oldest first. */
    @Volatile
    private var ids: List<String> = read()

    fun all(): Set<String> = ids.toSet()

    suspend fun register(id: String) {
        require(id.isNotBlank() && id.length <= MAX_ID_LENGTH) { "Not an installation ID" }
        update { if (id in it) it else (it + id).takeLast(MAX_INSTALLATIONS) }
    }

    suspend fun remove(id: String) = update { it - id }

    private suspend fun update(change: (List<String>) -> List<String>) = mutex.withLock {
        val changed = change(ids)
        if (changed != ids) {
            ids = changed
            withContext(Dispatchers.IO) { write(changed) }
        }
    }

    private fun read(): List<String> {
        if (file == null || !file.exists()) return emptyList()
        return try {
            Json.decodeFromString<List<String>>(file.readText())
        } catch (e: IOException) {
            log.error("Couldn't read {}, starting with no installations", file, e)
            emptyList()
        } catch (e: SerializationException) {
            log.error("Couldn't read {}, starting with no installations", file, e)
            emptyList()
        }
    }

    /** Writes a new file and moves it into place, so a restart halfway through leaves the old list. */
    private fun write(ids: List<String>) {
        if (file == null) return
        try {
            file.toAbsolutePath().parent.createDirectories()
            val new = file.resolveSibling("${file.fileName}.new")
            new.writeText(Json.encodeToString(ids))
            new.moveTo(file, ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (e: IOException) {
            log.error("Couldn't write {}, these installations will be lost on a restart", file, e)
        }
    }
}
