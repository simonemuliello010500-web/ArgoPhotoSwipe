package com.argo.photoswipe

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

data class MediaFile(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val name: String,
    val dateMillis: Long,
    val size: Long,
    val durationMs: Long,
)

object MediaRepository {
    /** Legge foto e video dalla galleria (solo metadati, nessuna copia dei file). */
    fun load(context: Context): List<MediaFile> {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DURATION,
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        val imagesBase = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val videosBase = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

        val result = ArrayList<MediaFile>()
        context.contentResolver.query(collection, projection, selection, args, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val iType = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val iDur = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val video = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val taken = if (c.isNull(iTaken)) 0L else c.getLong(iTaken)
                val added = if (c.isNull(iAdded)) 0L else c.getLong(iAdded) * 1000L
                result.add(
                    MediaFile(
                        id = id,
                        uri = ContentUris.withAppendedId(if (video) videosBase else imagesBase, id),
                        isVideo = video,
                        name = c.getString(iName) ?: "",
                        dateMillis = if (taken > 0) taken else added,
                        size = if (c.isNull(iSize)) 0L else c.getLong(iSize),
                        durationMs = if (c.isNull(iDur)) 0L else c.getLong(iDur),
                    )
                )
            }
        }
        return result
    }
}

/**
 * Salva le decisioni (tieni / da eliminare) in un piccolo file locale,
 * così puoi chiudere l'app e riprendere da dove eri.
 * Formato: una riga per evento -> "id,k" (tieni), "id,d" (elimina), "id,u" (annulla).
 */
class DecisionStore(context: Context) {
    private val file = File(context.filesDir, "decisions.log")

    /** @return mappa id -> true se da eliminare, false se da tenere */
    fun load(): Map<Long, Boolean> {
        val map = LinkedHashMap<Long, Boolean>()
        if (file.exists()) {
            file.forEachLine { line ->
                val parts = line.split(',')
                if (parts.size == 2) {
                    val id = parts[0].toLongOrNull()
                    if (id != null) {
                        when (parts[1]) {
                            "k" -> map[id] = false
                            "d" -> map[id] = true
                            "u" -> map.remove(id)
                        }
                    }
                }
            }
            // compatta il file
            file.writeText(map.entries.joinToString("") { "${it.key},${if (it.value) "d" else "k"}\n" })
        }
        return map
    }

    fun append(id: Long, code: String) {
        file.appendText("$id,$code\n")
    }
}
