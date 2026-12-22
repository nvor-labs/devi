package org.vorkinn.devi.notifications

import java.io.IOException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory

/** A list kept in [file], so that it survives a deploy. Without one, as when running locally, nothing is kept. */
internal class JsonFile<T>(private val file: Path?, item: KSerializer<T>) {
    private val log = LoggerFactory.getLogger(JsonFile::class.java)
    private val serializer = ListSerializer(item)

    /** Empty if there's nothing to read. */
    fun read(): List<T> {
        if (file == null || !file.exists()) return emptyList()
        return try {
            Json.decodeFromString(serializer, file.readText())
        } catch (e: IOException) {
            log.error("Couldn't read {}, starting with an empty list", file, e)
            emptyList()
        } catch (e: SerializationException) {
            log.error("Couldn't read {}, starting with an empty list", file, e)
            emptyList()
        }
    }

    /** Writes a new file and moves it into place, so a restart halfway through leaves the old list. */
    fun write(items: List<T>) {
        if (file == null) return
        try {
            file.toAbsolutePath().parent.createDirectories()
            val new = file.resolveSibling("${file.fileName}.new")
            new.writeText(Json.encodeToString(serializer, items))
            new.moveTo(file, ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (e: IOException) {
            log.error("Couldn't write {}, what's new in it will be lost on a restart", file, e)
        }
    }
}
