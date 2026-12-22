package org.vorkinn.devi

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.io.FileNotFoundException
import org.junit.rules.ExternalResource
import org.robolectric.Robolectric

/** The phone's gallery, which Robolectric lacks. Like Android's, it hides a picture for as long as it's pending. */
class TestGallery : ExternalResource() {
    class Picture(val values: ContentValues, val file: File)

    /** Whether there is no room for another picture. */
    var full = false
    private val rows = mutableMapOf<Long, Picture>()

    val pictures: List<Picture>
        get() = rows.values.filter { it.values.getAsInteger(MediaStore.MediaColumns.IS_PENDING) != 1 }

    /** With the pending ones. */
    val size: Int
        get() = rows.size

    override fun before() {
        Robolectric.buildContentProvider(Provider::class.java).create(MediaStore.AUTHORITY).get().gallery = this
    }

    class Provider : ContentProvider() {
        lateinit var gallery: TestGallery

        override fun onCreate() = true

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val id = gallery.rows.size + 1L
            val file = File.createTempFile("picture", ".png").apply { deleteOnExit() }
            gallery.rows[id] = Picture(ContentValues(values), file)
            return ContentUris.withAppendedId(uri, id)
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (gallery.full) throw FileNotFoundException("No space left on device")
            val file = gallery.rows.getValue(ContentUris.parseId(uri)).file
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int {
            gallery.rows.getValue(ContentUris.parseId(uri)).values.putAll(values)
            return 1
        }

        override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int {
            gallery.rows.remove(ContentUris.parseId(uri))
            return 1
        }

        override fun getType(uri: Uri) = "image/png"

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            args: Array<out String>?,
            sortOrder: String?,
        ) = null
    }
}
