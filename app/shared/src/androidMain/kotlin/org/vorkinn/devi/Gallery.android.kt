package org.vorkinn.devi

import android.content.ContentResolver
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Before Android 10, adding a picture takes a permission for all the files on the phone. */
@Composable
internal actual fun rememberGallery(): Gallery? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { MediaStoreGallery(resolver) }
}

@RequiresApi(Build.VERSION_CODES.Q)
private class MediaStoreGallery(private val resolver: ContentResolver) : Gallery {

    override suspend fun save(png: ByteArray, title: String, takenAt: Instant): Boolean =
        withContext(Dispatchers.IO) {
            try {
                add(png, title, takenAt)
                true
            } catch (e: IOException) {
                Log.w("Gallery", "Couldn't save a picture", e)
                false
            } catch (e: IllegalStateException) {
                Log.w("Gallery", "Couldn't save a picture", e)
                false
            }
        }

    private fun add(png: ByteArray, title: String, takenAt: Instant) {
        val time = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date(takenAt.toEpochMilliseconds()))
        val picture =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$title $time.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Devi")
                put(MediaStore.Images.Media.DATE_TAKEN, takenAt.toEpochMilliseconds())
                // Nobody else sees it before all of it is there.
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        val pictures = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(pictures, picture) ?: throw IOException("The gallery took no picture")
        var saved = false
        try {
            val file = resolver.openOutputStream(uri) ?: throw IOException("The gallery opened no file")
            file.use { it.write(png) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            saved = true
        } finally {
            if (!saved) resolver.delete(uri, null, null)
        }
    }
}
