package com.argo.photoswipe

import android.app.Application
import android.content.IntentSender
import android.provider.MediaStore
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(private val app: Application) : AndroidViewModel(app) {

    private val store = DecisionStore(app)

    /** id -> true = da eliminare, false = da tenere */
    private val decisions = mutableStateMapOf<Long, Boolean>()
    private val undoStack = mutableStateListOf<Long>()

    var allItems by mutableStateOf<List<MediaFile>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var newestFirst by mutableStateOf(true)
        private set
    var deleteIntent by mutableStateOf<IntentSender?>(null)
        private set
    var resultMessage by mutableStateOf<String?>(null)
        private set

    /** Elementi ancora da valutare, nell'ordine scelto. */
    val queue by derivedStateOf { allItems.filter { it.id !in decisions } }

    /** Elementi segnati da eliminare. */
    val marked by derivedStateOf { allItems.filter { decisions[it.id] == true } }

    val canUndo: Boolean get() = undoStack.isNotEmpty()

    fun load() {
        viewModelScope.launch {
            loading = true
            val (items, saved) = withContext(Dispatchers.IO) {
                MediaRepository.load(app) to store.load()
            }
            decisions.clear()
            decisions.putAll(saved)
            undoStack.clear()
            allItems = sorted(items)
            loading = false
        }
    }

    private fun sorted(list: List<MediaFile>): List<MediaFile> =
        if (newestFirst) list.sortedByDescending { it.dateMillis } else list.sortedBy { it.dateMillis }

    fun toggleOrder() {
        newestFirst = !newestFirst
        allItems = sorted(allItems)
    }

    fun swipe(item: MediaFile, delete: Boolean) {
        decisions[item.id] = delete
        undoStack.add(item.id)
        store.append(item.id, if (delete) "d" else "k")
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val id = undoStack.removeAt(undoStack.lastIndex)
        decisions.remove(id)
        store.append(id, "u")
    }

    /** Dalla schermata di revisione: tieni questo elemento invece di eliminarlo. */
    fun keep(item: MediaFile) {
        decisions[item.id] = false
        store.append(item.id, "k")
    }

    // ---------- Eliminazione (conferma di sistema Android) ----------

    private var permanent = false
    private var remaining: List<List<MediaFile>> = emptyList()
    private var currentChunk: List<MediaFile> = emptyList()
    private var doneCount = 0
    private var doneBytes = 0L

    fun startDelete(permanently: Boolean) {
        val list = marked
        if (list.isEmpty()) return
        permanent = permanently
        remaining = list.chunked(300)
        doneCount = 0
        doneBytes = 0L
        nextChunk()
    }

    private fun nextChunk() {
        if (remaining.isEmpty()) {
            resultMessage = summary()
            return
        }
        currentChunk = remaining.first()
        remaining = remaining.drop(1)
        val resolver = app.contentResolver
        val uris = currentChunk.map { it.uri }
        deleteIntent = if (permanent) {
            MediaStore.createDeleteRequest(resolver, uris).intentSender
        } else {
            MediaStore.createTrashRequest(resolver, uris, true).intentSender
        }
    }

    fun onDeleteResult(ok: Boolean) {
        deleteIntent = null
        if (!ok) {
            remaining = emptyList()
            resultMessage = if (doneCount > 0) summary() else "Operazione annullata. Non è stato eliminato nulla."
            return
        }
        val ids = currentChunk.map { it.id }.toSet()
        doneCount += currentChunk.size
        doneBytes += currentChunk.sumOf { it.size }
        for (id in ids) {
            decisions.remove(id)
            undoStack.remove(id)
            store.append(id, "u")
        }
        allItems = allItems.filterNot { it.id in ids }
        nextChunk()
    }

    private fun summary(): String {
        val what = if (permanent) "Eliminati definitivamente" else "Spostati nel cestino"
        val tail = if (permanent) "" else "\nLi trovi nel cestino della Galleria per 30 giorni."
        return "$what: $doneCount elementi (${formatSize(doneBytes)} liberati).$tail"
    }

    fun dismissResult() {
        resultMessage = null
    }
}
