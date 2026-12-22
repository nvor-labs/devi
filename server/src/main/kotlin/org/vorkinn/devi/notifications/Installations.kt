package org.vorkinn.devi.notifications

import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.serializer

private const val MAX_ID_LENGTH = 512

/** Far more than one person's devices, and reinstalling the app leaves an old ID behind. */
private const val MAX_INSTALLATIONS = 100

/** The Firebase installation IDs of the apps to notify, kept in [file] as [JsonFile] describes. */
class Installations(file: Path?) {
    private val file = JsonFile(file, String.serializer())
    private val mutex = Mutex()

    /** Oldest first. */
    @Volatile private var ids: List<String> = this.file.read()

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
            withContext(Dispatchers.IO) { file.write(changed) }
        }
    }
}
