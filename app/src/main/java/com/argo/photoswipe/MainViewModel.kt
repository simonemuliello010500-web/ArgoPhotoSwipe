package com.argo.photoswipe

import android.app.Application
import android.content.ContentValues
import android.content.IntentSender
import android.graphics.Bitmap
import android.provider.MediaStore
import android.util.Size
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class SortMode(val label: String) {
    RECENT("Recenti ↓"),
    OLDEST("Vecchie ↑"),
    BIGGEST("Più pesanti"),
}

enum class TypeFilter(val label: String) {
    ALL("Tutti"),
    PHOTO("Foto"),
    VIDEO("Video"),
}

class MonthInfo(val key: Int, val label: String, val total: Int, val pending: Int)

private val zone: java.time.ZoneId = java.time.ZoneId.systemDefault()

internal fun monthKey(ms: Long): Int {
    val d = java.time.Instant.ofEpochMilli(ms).atZone(zone)
    return d.year * 100 + d.monthValue
}

private fun monthLabel(key: Int): String {
    val name = java.time.Month.of(key % 100)
        .getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ITALY)
    return name.replaceFirstChar { it.uppercase() } + " " + (key / 100)
}

class DupGroup(val items: List<MediaFile>) {
    val best: MediaFile = items.maxByOrNull { it.size } ?: items.first()
    val reclaimable: Long = items.sumOf { it.size } - best.size
}

class MainViewModel(private val app: Application) : AndroidViewModel(app) {

    private val store = DecisionStore(app)
    private val stats = StatsStore(app)
    private val hashStore = HashStore(app)
    private val qualityStore = QualityStore(app)

    /** id -> KEEP / DELETE / FAV */
    private val decisions = mutableStateMapOf<Long, Int>()

    /** id decisi, in ordine cronologico (il più recente in fondo) */
    private val order = mutableStateListOf<Long>()
    private val undoStack = mutableStateListOf<Long>()

    var allItems by mutableStateOf<List<MediaFile>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var sortMode by mutableStateOf(SortMode.RECENT)
        private set
    var typeFilter by mutableStateOf(TypeFilter.ALL)
        private set
    var folderFilter by mutableStateOf<String?>(null)
        private set
    var monthFilter by mutableStateOf<Int?>(null)
        private set
    private var frontId by mutableStateOf<Long?>(null)

    var deleteIntent by mutableStateOf<IntentSender?>(null)
        private set
    var moveIntent by mutableStateOf<IntentSender?>(null)
        private set
    var resultMessage by mutableStateOf<String?>(null)
        private set

    // statistiche e impostazioni
    var todayCount by mutableStateOf(0)
        private set
    var streak by mutableStateOf(0)
        private set
    var goal by mutableStateOf(100)
        private set
    var deletedTotal by mutableStateOf(0L)
        private set
    var freedTotal by mutableStateOf(0L)
        private set
    var reminderOn by mutableStateOf(false)
        private set
    var reminderHour by mutableStateOf(20)
        private set

    // doppioni
    var dupGroups by mutableStateOf<List<DupGroup>>(emptyList())
        private set
    var dupScanning by mutableStateOf(false)
        private set
    var dupDone by mutableStateOf(false)
        private set
    var dupProgress by mutableStateOf(0 to 0)
        private set

    // foto scure / sfocate
    private var qualData by mutableStateOf<Map<Long, IntArray>>(emptyMap())
    var qualScanning by mutableStateOf(false)
        private set
    var qualDone by mutableStateOf(false)
        private set
    var qualProgress by mutableStateOf(0 to 0)
        private set

    val qualityList by derivedStateOf {
        val q = qualData
        val out = ArrayList<QualityItem>()
        for (m in allItems) {
            if (m.isVideo || decisions[m.id] != null) continue
            val d = q[m.id] ?: continue
            if (d[0] < DARK_THRESHOLD) out.add(QualityItem(m, "Scura", d[0]))
            else if (d[1] < BLUR_THRESHOLD) out.add(QualityItem(m, "Sfocata", d[1]))
        }
        out.sortedWith(compareBy({ it.reason }, { it.score }))
    }

    val months by derivedStateOf {
        allItems.groupBy { monthKey(it.dateMillis) }
            .map { (k, list) -> MonthInfo(k, monthLabel(k), list.size, list.count { it.id !in decisions }) }
            .sortedByDescending { it.key }
    }

    val byId by derivedStateOf { allItems.associateBy { it.id } }

    /** Elementi che rispettano i filtri correnti. */
    val inScope by derivedStateOf { allItems.filter { matches(it) } }

    /** Elementi ancora da valutare, nell'ordine scelto. */
    val queue by derivedStateOf {
        val q = inScope.filter { it.id !in decisions }
        val f = frontId
        val idx = if (f == null) -1 else q.indexOfFirst { it.id == f }
        if (idx > 0) listOf(q[idx]) + q.filterIndexed { i, _ -> i != idx } else q
    }

    val marked by derivedStateOf { allItems.filter { decisions[it.id] == DELETE } }
    val recentKept by derivedStateOf {
        order.asReversed().filter { decisions[it] == KEEP }.take(80).mapNotNull { byId[it] }
    }
    val favorites by derivedStateOf {
        order.asReversed().filter { decisions[it] == FAV }.mapNotNull { byId[it] }
    }
    val folders by derivedStateOf {
        allItems.groupBy { it.folder }
            .map { (path, list) -> FolderInfo(path, list.first().bucket, list.size) }
            .sortedByDescending { it.count }
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val filterActive: Boolean get() = typeFilter != TypeFilter.ALL || folderFilter != null || monthFilter != null

    private fun matches(m: MediaFile): Boolean {
        val typeOk = when (typeFilter) {
            TypeFilter.ALL -> true
            TypeFilter.PHOTO -> !m.isVideo
            TypeFilter.VIDEO -> m.isVideo
        }
        val f = folderFilter
        val mk = monthFilter
        return typeOk && (f == null || m.folder == f) && (mk == null || monthKey(m.dateMillis) == mk)
    }

    // ---------------------------------------------------------------- caricamento

    fun load() {
        viewModelScope.launch {
            loading = true
            val (items, saved) = withContext(Dispatchers.IO) {
                MediaRepository.load(app) to store.load()
            }
            decisions.clear()
            decisions.putAll(saved)
            order.clear()
            order.addAll(saved.keys)
            undoStack.clear()
            allItems = sorted(items)
            goal = stats.goal
            reminderOn = stats.reminderOn
            reminderHour = stats.reminderHour
            deletedTotal = stats.deletedCount
            freedTotal = stats.freedBytes
            refreshStats()
            loading = false
        }
    }

    private fun sorted(list: List<MediaFile>): List<MediaFile> = when (sortMode) {
        SortMode.RECENT -> list.sortedByDescending { it.dateMillis }
        SortMode.OLDEST -> list.sortedBy { it.dateMillis }
        SortMode.BIGGEST -> list.sortedByDescending { it.size }
    }

    fun cycleSort() {
        sortMode = SortMode.values()[(sortMode.ordinal + 1) % SortMode.values().size]
        allItems = sorted(allItems)
    }

    fun changeTypeFilter(t: TypeFilter) {
        typeFilter = t
    }

    fun changeFolderFilter(path: String?) {
        folderFilter = path
    }

    fun changeMonthFilter(key: Int?) {
        monthFilter = key
    }

    fun resetFilters() {
        typeFilter = TypeFilter.ALL
        folderFilter = null
        monthFilter = null
    }

    /** Porta un elemento in cima alla coda (dalla griglia). */
    fun focus(item: MediaFile) {
        frontId = item.id
    }

    /** Applica la stessa decisione a molti elementi (selezione multipla). */
    fun bulk(ids: Collection<Long>, decision: Int) {
        for (id in ids) decide(id, decision)
    }

    private fun refreshStats() {
        todayCount = stats.todayCount()
        streak = stats.streak()
    }

    // ---------------------------------------------------------------- decisioni

    private fun decide(id: Long, decision: Int) {
        decisions[id] = decision
        order.remove(id)
        order.add(id)
        store.append(id, DecisionStore.codeOf(decision))
    }

    fun swipe(item: MediaFile, decision: Int) {
        decide(item.id, decision)
        undoStack.add(item.id)
        stats.recordSwipe()
        refreshStats()
        TodayWidget.refresh(app)
        if (frontId == item.id) frontId = null
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val id = undoStack.removeAt(undoStack.lastIndex)
        decisions.remove(id)
        order.remove(id)
        store.append(id, "u")
        stats.undoSwipe()
        refreshStats()
        TodayWidget.refresh(app)
        frontId = id
    }

    /** Dalla schermata di revisione: tieni questo elemento invece di eliminarlo. */
    fun keep(item: MediaFile) {
        decide(item.id, KEEP)
    }

    /** Rimette un elemento già deciso in cima alla coda, per rivalutarlo. */
    fun reconsider(item: MediaFile) {
        decisions.remove(item.id)
        order.remove(item.id)
        store.append(item.id, "u")
        resetFilters()
        frontId = item.id
    }

    // ---------------------------------------------------------------- impostazioni

    fun changeGoal(value: Int) {
        goal = value.coerceIn(25, 1000)
        stats.goal = goal
    }

    fun setReminder(on: Boolean, hour: Int) {
        reminderOn = on
        reminderHour = hour.coerceIn(0, 23)
        stats.reminderOn = on
        stats.reminderHour = reminderHour
        if (on) Reminder.schedule(app, reminderHour) else Reminder.cancel(app)
    }

    // ---------------------------------------------------------------- eliminazione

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
        val bytes = currentChunk.sumOf { it.size }
        doneCount += currentChunk.size
        doneBytes += bytes
        stats.recordDeleted(currentChunk.size, bytes)
        deletedTotal = stats.deletedCount
        freedTotal = stats.freedBytes
        for (id in ids) {
            decisions.remove(id)
            undoStack.remove(id)
            order.remove(id)
            store.append(id, "u")
        }
        allItems = allItems.filterNot { it.id in ids }
        dupGroups = dupGroups.mapNotNull { g ->
            val left = g.items.filterNot { it.id in ids }
            if (left.size > 1) DupGroup(left) else null
        }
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

    // ---------------------------------------------------------------- sposta in una cartella

    private var moveItem: MediaFile? = null
    private var moveDest = ""

    /** Cartelle in cui si può spostare il file (Android limita le cartelle per tipo di file). */
    fun destinationsFor(item: MediaFile): List<String> {
        val tops = if (item.isVideo) listOf("Movies/", "DCIM/") else listOf("Pictures/", "DCIM/")
        val existing = folders.map { it.path }
            .filter { p -> p != item.folder && tops.any { p.startsWith(it) } }
            .take(8)
        val fresh = if (item.isVideo) "Movies/Argo/" else "Pictures/Argo/"
        return (existing + fresh).distinct().filter { it != item.folder }
    }

    fun startMove(item: MediaFile, destination: String) {
        moveItem = item
        moveDest = destination
        moveIntent = MediaStore.createWriteRequest(app.contentResolver, listOf(item.uri)).intentSender
    }

    fun onMoveResult(ok: Boolean) {
        moveIntent = null
        val item = moveItem ?: return
        if (!ok) return
        viewModelScope.launch {
            val done = withContext(Dispatchers.IO) {
                try {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, moveDest)
                    }
                    app.contentResolver.update(item.uri, values, null, null) > 0
                } catch (e: Exception) {
                    false
                }
            }
            if (done) {
                val bucket = moveDest.trimEnd('/').substringAfterLast('/')
                allItems = allItems.map { if (it.id == item.id) it.copy(folder = moveDest, bucket = bucket) else it }
                resultMessage = "Spostato in $moveDest"
            } else {
                resultMessage = "Non sono riuscito a spostare il file."
            }
        }
    }

    // ---------------------------------------------------------------- doppioni e simili

    fun scanDuplicates() {
        if (dupScanning) return
        dupScanning = true
        dupDone = false
        viewModelScope.launch {
            val images = allItems.filter { !it.isVideo }
            val hashes = withContext(Dispatchers.IO) { hashStore.load() }
            val todo = images.filter { it.id !in hashes }
            dupProgress = 0 to todo.size
            val gate = Semaphore(4)
            for (chunk in todo.chunked(200)) {
                val results = withContext(Dispatchers.IO) {
                    chunk.map { m -> async { gate.withPermit { hashOf(m) } } }.awaitAll()
                }
                val pairs = ArrayList<Pair<Long, Long>>()
                for (i in chunk.indices) {
                    val h = results[i]
                    if (h != null) {
                        hashes[chunk[i].id] = h
                        pairs.add(chunk[i].id to h)
                    }
                }
                withContext(Dispatchers.IO) { hashStore.append(pairs) }
                dupProgress = (dupProgress.first + chunk.size) to todo.size
            }
            dupGroups = withContext(Dispatchers.Default) { groupDuplicates(images, hashes) }
            dupScanning = false
            dupDone = true
        }
    }

    private fun hashOf(m: MediaFile): Long? = try {
        val bmp = app.contentResolver.loadThumbnail(m.uri, Size(96, 96), null)
        dhash(bmp)
    } catch (e: Exception) {
        null
    }

    private fun dhash(src: Bitmap): Long {
        val b = Bitmap.createScaledBitmap(src, 9, 8, true)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                if (luma(b.getPixel(x, y)) > luma(b.getPixel(x + 1, y))) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    private fun luma(p: Int): Int =
        (android.graphics.Color.red(p) * 299 + android.graphics.Color.green(p) * 587 + android.graphics.Color.blue(p) * 114) / 1000

    private fun groupDuplicates(items: List<MediaFile>, hashes: Map<Long, Long>): List<DupGroup> {
        val list = items.filter { (hashes[it.id] ?: 0L) != 0L }
        val n = list.size
        val h = LongArray(n) { hashes[list[it].id] ?: 0L }
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var a = x
            while (parent[a] != a) {
                parent[a] = parent[parent[a]]
                a = parent[a]
            }
            return a
        }
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                if (java.lang.Long.bitCount(h[i] xor h[j]) <= 5) {
                    val a = find(i)
                    val b = find(j)
                    if (a != b) parent[a] = b
                }
            }
        }
        return (0 until n)
            .groupBy { find(it) }
            .values
            .filter { it.size > 1 }
            .map { idxs -> DupGroup(idxs.map { list[it] }) }
            .sortedByDescending { it.reclaimable }
    }

    /** Tiene la migliore del gruppo e segna le altre da eliminare. */
    fun markGroup(g: DupGroup) {
        for (m in g.items) {
            if (m.id == g.best.id) {
                if (decisions[m.id] != FAV) decide(m.id, KEEP)
            } else {
                decide(m.id, DELETE)
            }
        }
    }

    fun markAllGroups() {
        dupGroups.forEach { markGroup(it) }
    }

    /** Tocco su una miniatura: alterna tra tenere ed eliminare. */
    fun toggleDup(m: MediaFile) {
        decide(m.id, if (decisions[m.id] == DELETE) KEEP else DELETE)
    }

    fun decisionOf(id: Long): Int? = decisions[id]

    // ---------------------------------------------------------------- foto scure o sfocate

    fun scanQuality() {
        if (qualScanning) return
        qualScanning = true
        qualDone = false
        viewModelScope.launch {
            val images = allItems.filter { !it.isVideo }
            val data = HashMap<Long, IntArray>()
            data.putAll(withContext(Dispatchers.IO) { qualityStore.load() })
            val todo = images.filter { it.id !in data }
            qualProgress = 0 to todo.size
            val gate = Semaphore(4)
            for (chunk in todo.chunked(200)) {
                val results = withContext(Dispatchers.IO) {
                    chunk.map { m -> async { gate.withPermit { qualityOf(m) } } }.awaitAll()
                }
                val rows = ArrayList<Pair<Long, IntArray>>()
                for (i in chunk.indices) {
                    val r = results[i]
                    if (r != null) {
                        data[chunk[i].id] = r
                        rows.add(chunk[i].id to r)
                    }
                }
                withContext(Dispatchers.IO) { qualityStore.append(rows) }
                qualProgress = (qualProgress.first + chunk.size) to todo.size
            }
            qualData = data
            qualScanning = false
            qualDone = true
        }
    }

    private fun qualityOf(m: MediaFile): IntArray? = try {
        analyzeQuality(app.contentResolver.loadThumbnail(m.uri, Size(128, 128), null))
    } catch (e: Exception) {
        null
    }
}
