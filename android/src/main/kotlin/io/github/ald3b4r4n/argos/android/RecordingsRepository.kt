package io.github.ald3b4r4n.argos.android

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import io.github.ald3b4r4n.argos.core.RecordingItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lê, reproduz, compartilha e exclui vídeos gravados pelo Argos em Movies/Argos via MediaStore. */
class RecordingsRepository(private val context: Context) {

    suspend fun listRecordings(): List<RecordingItem> = withContext(Dispatchers.IO) {
        val out = mutableListOf<RecordingItem>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.RELATIVE_PATH,
        )
        val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Video.Media.IS_PENDING} = 0"
        val args = arrayOf("%Argos%")
        val sort = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                sort,
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val wCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val hCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val name = c.getString(nameCol) ?: "Argos.mp4"
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    out += RecordingItem(
                        id = id.toString(),
                        fileName = name,
                        pathOrUri = uri.toString(),
                        sizeBytes = c.getLong(sizeCol),
                        durationMs = c.getLong(durCol),
                        createdAtMs = c.getLong(dateCol) * 1000L,
                        extension = name.substringAfterLast('.', "MP4").uppercase(),
                        width = c.getInt(wCol),
                        height = c.getInt(hCol),
                    )
                }
            }
        }
        out
    }

    suspend fun loadThumbnail(uriStr: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.loadThumbnail(Uri.parse(uriStr), Size(320, 180), null)
        }.getOrNull()
    }

    fun play(item: RecordingItem) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(item.pathOrUri), mimeFor(item.extension))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun share(item: RecordingItem) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeFor(item.extension)
            putExtra(Intent.EXTRA_STREAM, Uri.parse(item.pathOrUri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Compartilhar gravação").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }

    suspend fun delete(item: RecordingItem): Boolean = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.delete(Uri.parse(item.pathOrUri), null, null) > 0 }.getOrDefault(false)
    }

    private fun mimeFor(ext: String): String = when (ext.lowercase()) {
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        else -> "video/mp4"
    }
}
