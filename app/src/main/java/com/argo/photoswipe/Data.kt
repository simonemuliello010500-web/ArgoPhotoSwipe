package com.argo.photoswipe

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.time.LocalDate

const val KEEP = 0
const val DELETE = 1
const val FAV = 2

data class MediaFile(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val name: String,
    val dateMillis: Long,
    val size: Long,
    val durationMs: Long,
    val folder: String,
    val bucket: String,
)

data class FolderInfo(val path: String, val label: String, val count: Int)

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
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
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
            val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val iBucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val video = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val taken = if (c.isNull(iTaken)) 0L else c.getLong(iTaken)
                val added = if (c.isNull(iAdded)) 0L else c.getLong(iAdded) * 1000L
                val path = c.getString(iPath) ?: ""
                result.add(
                    MediaFile(
                        id = id,
                        uri = ContentUris.withAppendedId(if (video) videosBase else imagesBase, id),
                        isVideo = video,
                        name = c.getString(iName) ?: "",
                        dateMillis = if (taken > 0) taken else added,
                        size = if (c.isNull(iSize)) 0L else c.getLong(iSize),
                        durationMs = if (c.isNull(iDur)) 0L else c.getLong(iDur),
                        folder = path,
                        bucket = c.getString(iBucket) ?: path.trimEnd('/').substringAfterLast('/'),
                    )
                )
            }
        }
        return result
    }
}

/**
 * Salva le decisioni in un piccolo file locale, così puoi chiudere l'app e riprendere.
 * Una riga per evento: "id,k" (tieni), "id,d" (elimina), "id,f" (preferita), "id,u" (annulla).
 * L'ordine delle righe è l'ordine cronologico delle decisioni.
 */
class DecisionStore(context: Context) {
    private val file = File(context.filesDir, "decisions.log")

    /** @return mappa id -> KEEP / DELETE / FAV, in ordine cronologico (l'ultima è la più recente) */
    fun load(): LinkedHashMap<Long, Int> {
        val map = LinkedHashMap<Long, Int>()
        if (file.exists()) {
            file.forEachLine { line ->
                val parts = line.split(',')
                if (parts.size == 2) {
                    val id = parts[0].toLongOrNull()
                    if (id != null) {
                        when (parts[1]) {
                            "k" -> { map.remove(id); map[id] = KEEP }
                            "d" -> { map.remove(id); map[id] = DELETE }
                            "f" -> { map.remove(id); map[id] = FAV }
                            "u" -> map.remove(id)
                        }
                    }
                }
            }
            file.writeText(map.entries.joinToString("") { "${it.key},${codeOf(it.value)}\n" })
        }
        return map
    }

    fun append(id: Long, code: String) {
        file.appendText("$id,$code\n")
    }

    companion object {
        fun codeOf(decision: Int): String = when (decision) {
            DELETE -> "d"
            FAV -> "f"
            else -> "k"
        }
    }
}

/** Impronte delle immagini già calcolate, per non rifare l'analisi dei doppioni. */
class HashStore(context: Context) {
    private val file = File(context.filesDir, "hashes.txt")

    fun load(): MutableMap<Long, Long> {
        val map = HashMap<Long, Long>()
        if (file.exists()) {
            file.forEachLine { line ->
                val parts = line.split(',')
                if (parts.size == 2) {
                    val id = parts[0].toLongOrNull()
                    val h = try { java.lang.Long.parseUnsignedLong(parts[1], 16) } catch (e: NumberFormatException) { null }
                    if (id != null && h != null) map[id] = h
                }
            }
        }
        return map
    }

    fun append(entries: List<Pair<Long, Long>>) {
        if (entries.isEmpty()) return
        file.appendText(entries.joinToString("") { "${it.first},${java.lang.Long.toHexString(it.second)}\n" })
    }
}

/** Statistiche e impostazioni (obiettivo giornaliero, promemoria). Tutto locale. */
class StatsStore(context: Context) {
    private val p = context.getSharedPreferences("stats", Context.MODE_PRIVATE)

    var goal: Int
        get() = p.getInt("goal", 100)
        set(v) { p.edit().putInt("goal", v).apply() }
    var reminderOn: Boolean
        get() = p.getBoolean("reminderOn", false)
        set(v) { p.edit().putBoolean("reminderOn", v).apply() }
    var reminderHour: Int
        get() = p.getInt("reminderHour", 20)
        set(v) { p.edit().putInt("reminderHour", v).apply() }

    val deletedCount: Long get() = p.getLong("deletedCount", 0L)
    val freedBytes: Long get() = p.getLong("freedBytes", 0L)

    private fun today(): Long = LocalDate.now().toEpochDay()

    fun todayCount(): Int = if (p.getLong("day", -1L) == today()) p.getInt("dayCount", 0) else 0

    fun recordSwipe() {
        val t = today()
        val days = HashSet(p.getStringSet("days", emptySet()) ?: emptySet())
        days.add(t.toString())
        p.edit()
            .putLong("day", t)
            .putInt("dayCount", todayCount() + 1)
            .putStringSet("days", days)
            .apply()
    }

    fun undoSwipe() {
        val c = todayCount()
        if (c > 0) p.edit().putInt("dayCount", c - 1).apply()
    }

    fun recordDeleted(count: Int, bytes: Long) {
        p.edit()
            .putLong("deletedCount", deletedCount + count)
            .putLong("freedBytes", freedBytes + bytes)
            .apply()
    }

    /** Giorni consecutivi con almeno uno swipe (oggi, o fino a ieri). */
    fun streak(): Int {
        val days = (p.getStringSet("days", emptySet()) ?: emptySet()).mapNotNull { it.toLongOrNull() }.toSet()
        var d = today()
        if (d !in days) d -= 1
        var s = 0
        while (d in days) {
            s++
            d--
        }
        return s
    }
}
