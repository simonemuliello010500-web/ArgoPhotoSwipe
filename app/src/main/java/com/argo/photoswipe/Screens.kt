package com.argo.photoswipe

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------------------------------------------------------- utilità

fun formatSize(bytes: Long): String =
    if (bytes >= (1L shl 30)) String.format(Locale.ITALY, "%.1f GB", bytes / 1073741824.0)
    else String.format(Locale.ITALY, "%.0f MB", bytes / 1048576.0)

private val dateFormat = SimpleDateFormat("d MMM yyyy", Locale.ITALY)

fun formatDate(ms: Long): String = dateFormat.format(Date(ms))

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

private fun hasMediaPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED

private fun shareItem(context: Context, item: MediaFile) {
    val mime = context.contentResolver.getType(item.uri) ?: if (item.isVideo) "video/*" else "image/*"
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, item.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Condividi"))
}

private class SwipeCmd(val decision: Int)

// ---------------------------------------------------------------- root

@Composable
fun AppRoot(vm: MainViewModel, permTick: Int) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasMediaPermission(context)) }
    LaunchedEffect(permTick) { granted = hasMediaPermission(context) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasMediaPermission(context)
    }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onDeleteResult(it.resultCode == Activity.RESULT_OK)
    }
    val moveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onMoveResult(it.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(granted) { if (granted) vm.load() }

    val pendingDelete = vm.deleteIntent
    LaunchedEffect(pendingDelete) {
        if (pendingDelete != null) deleteLauncher.launch(IntentSenderRequest.Builder(pendingDelete).build())
    }
    val pendingMove = vm.moveIntent
    LaunchedEffect(pendingMove) {
        if (pendingMove != null) moveLauncher.launch(IntentSenderRequest.Builder(pendingMove).build())
    }

    var route by rememberSaveable { mutableStateOf("swipe") }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            !granted -> PermissionScreen(
                onRequest = {
                    permLauncher.launch(
                        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
                    )
                },
                onSettings = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                },
            )
            route == "review" -> ReviewScreen(vm = vm, onBack = { route = "swipe" })
            route == "stats" -> StatsScreen(vm = vm, onBack = { route = "swipe" })
            route == "recent" -> RecentScreen(vm = vm, onBack = { route = "swipe" })
            route == "dups" -> DuplicatesScreen(vm = vm, onBack = { route = "swipe" }, onReview = { route = "review" })
            else -> SwipeScreen(vm = vm, navigate = { route = it })
        }
    }

    vm.resultMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = vm::dismissResult,
            title = { Text("Fatto") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = vm::dismissResult) { Text("OK") } },
        )
    }
}

// ---------------------------------------------------------------- permessi

@Composable
private fun PermissionScreen(onRequest: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("ArgoPhotoSwipe", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Per mostrarti foto e video serve il permesso di leggere la galleria.\n\n" +
                "L'app non ha accesso a internet: niente esce mai dal tuo telefono.\n\n" +
                "Scegli \"Consenti tutto\" quando Android te lo chiede.",
            Modifier.padding(vertical = 24.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onRequest, Modifier.fillMaxWidth()) { Text("Concedi accesso") }
        TextButton(onClick = onSettings) { Text("Apri impostazioni app") }
    }
}

// ---------------------------------------------------------------- swipe

@Composable
private fun SwipeScreen(vm: MainViewModel, navigate: (String) -> Unit) {
    val context = LocalContext.current
    val queue = vm.queue
    val current = queue.firstOrNull()
    val total = vm.inScope.size
    val markedCount = vm.marked.size
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    var cmd by remember { mutableStateOf<SwipeCmd?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }

    val cardArea: @Composable (Modifier) -> Unit = { mod ->
        Box(mod.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            when {
                vm.loading -> CircularProgressIndicator()
                total == 0 -> Text(
                    if (vm.filterActive) "Nessun elemento con questi filtri." else "Nessuna foto o video trovati.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                current == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Hai finito! 🎉", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (markedCount > 0) "Ora puoi eliminare i $markedCount elementi segnati." else "Non c'è niente da eliminare.",
                        Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> key(current.id) {
                    SwipeCard(
                        item = current,
                        cmd = cmd,
                        onDecision = { decision ->
                            cmd = null
                            vm.swipe(current, decision)
                        },
                        modifier = Modifier.fillMaxHeight().widthIn(max = 640.dp).fillMaxWidth(),
                    )
                }
            }
        }
    }

    val infoAndActions: @Composable () -> Unit = {
        if (current != null) {
            val meta = buildString {
                append(formatDate(current.dateMillis))
                append(" · ").append(formatSize(current.size))
                if (current.isVideo) append(" · ").append(formatDuration(current.durationMs))
            }
            Text(current.name, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
            Text(
                "$meta\n${current.folder}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row {
                TextButton(onClick = { shareItem(context, current) }) { Text("Condividi") }
                TextButton(onClick = { showMove = true }) { Text("Sposta") }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledIconButton(
                onClick = { if (cmd == null) cmd = SwipeCmd(DELETE) },
                enabled = current != null,
                modifier = Modifier.size(64.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = ArgoColors.Delete),
            ) { Icon(Icons.Default.Close, "Elimina", Modifier.size(30.dp), tint = Color.White) }

            FilledTonalButton(onClick = vm::undo, enabled = vm.canUndo) { Text("↶") }

            FilledIconButton(
                onClick = { if (cmd == null) cmd = SwipeCmd(FAV) },
                enabled = current != null,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = ArgoColors.Primary),
            ) { Icon(Icons.Default.Star, "Preferita", Modifier.size(24.dp), tint = Color.White) }

            FilledIconButton(
                onClick = { if (cmd == null) cmd = SwipeCmd(KEEP) },
                enabled = current != null,
                modifier = Modifier.size(64.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = ArgoColors.Keep),
            ) { Icon(Icons.Default.Check, "Tieni", Modifier.size(30.dp), tint = Color.White) }
        }
    }

    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ArgoPhotoSwipe", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "${queue.size} da valutare su $total · oggi ${vm.todayCount}/${vm.goal}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = vm::cycleSort) { Text(vm.sortMode.label) }
            TextButton(onClick = { showFilters = true }) { Text(if (vm.filterActive) "Filtri •" else "Filtri") }
            Box {
                IconButton(onClick = { menuOpen = true }) { Text("⋮", fontSize = 22.sp) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Statistiche e promemoria") }, onClick = { menuOpen = false; navigate("stats") })
                    DropdownMenuItem(text = { Text("Tenute e preferite") }, onClick = { menuOpen = false; navigate("recent") })
                    DropdownMenuItem(text = { Text("Doppioni e simili") }, onClick = { menuOpen = false; navigate("dups") })
                }
            }
        }

        LinearProgressIndicator(
            progress = { if (total == 0) 0f else (total - queue.size).toFloat() / total },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )

        FilledTonalButton(onClick = { navigate("review") }, enabled = markedCount > 0, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Delete, contentDescription = null, Modifier.size(18.dp))
            Text("  Rivedi ed elimina ($markedCount)")
        }

        if (wide) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                cardArea(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    Text(
                        "Prossime",
                        Modifier.padding(top = 12.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NextPreview(queue.drop(1).take(6))
                    Column(Modifier.padding(top = 12.dp)) { infoAndActions() }
                }
            }
        } else {
            cardArea(Modifier.weight(1f).fillMaxWidth())
            infoAndActions()
        }
    }

    if (showFilters) FilterDialog(vm = vm, onClose = { showFilters = false })
    if (showMove && current != null) {
        MoveDialog(
            destinations = vm.destinationsFor(current),
            onPick = { dest ->
                showMove = false
                vm.startMove(current, dest)
            },
            onClose = { showMove = false },
        )
    }
}

@Composable
private fun NextPreview(items: List<MediaFile>) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.chunked(3).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowItems.forEach { m ->
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        AsyncImage(
                            model = m.uri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                repeat(3 - rowItems.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------------------------------------------------------------- filtri e sposta

@Composable
private fun FilterDialog(vm: MainViewModel, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Filtri") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TypeFilter.values().forEach { t ->
                        FilterChip(
                            selected = vm.typeFilter == t,
                            onClick = { vm.changeTypeFilter(t) },
                            label = { Text(t.label) },
                        )
                    }
                }
                Text(
                    "Cartella",
                    Modifier.padding(top = 16.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                )
                FolderRow("Tutte le cartelle", "${vm.allItems.size}", vm.folderFilter == null) { vm.changeFolderFilter(null) }
                vm.folders.forEach { f ->
                    FolderRow(f.label, "${f.count}", vm.folderFilter == f.path, f.path) { vm.changeFolderFilter(f.path) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Applica") } },
        dismissButton = {
            TextButton(onClick = {
                vm.changeTypeFilter(TypeFilter.ALL)
                vm.changeFolderFilter(null)
            }) { Text("Azzera") }
        },
    )
}

@Composable
private fun FolderRow(label: String, count: String, selected: Boolean, sub: String = "", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (sub.isNotEmpty()) {
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(count, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MoveDialog(destinations: List<String>, onPick: (String) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Sposta in…") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                destinations.forEach { d ->
                    Text(
                        d,
                        Modifier.fillMaxWidth().clickable { onPick(d) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Annulla") } },
    )
}

// ---------------------------------------------------------------- carta

@Composable
private fun SwipeCard(
    item: MediaFile,
    cmd: SwipeCmd?,
    onDecision: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    var heightPx by remember { mutableFloatStateOf(1f) }
    var decided by remember { mutableStateOf(false) }
    val decisionCallback by rememberUpdatedState(onDecision)

    fun fling(decision: Int) {
        if (decided) return
        decided = true
        scope.launch {
            when (decision) {
                DELETE -> offsetX.animateTo(-widthPx * 1.5f, tween(220))
                KEEP -> offsetX.animateTo(widthPx * 1.5f, tween(220))
                else -> offsetY.animateTo(-heightPx * 1.3f, tween(220))
            }
            decisionCallback(decision)
        }
    }

    LaunchedEffect(cmd) { if (cmd != null) fling(cmd.decision) }

    val px = (offsetX.value / (widthPx * 0.3f)).coerceIn(-1f, 1f)
    val py = (-offsetY.value / (heightPx * 0.2f)).coerceIn(0f, 1f)
    val favMode = py > abs(px)

    Box(
        modifier
            .onSizeChanged {
                widthPx = it.width.toFloat().coerceAtLeast(1f)
                heightPx = it.height.toFloat().coerceAtLeast(1f)
            }
            .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
            .graphicsLayer { rotationZ = offsetX.value / widthPx * 12f }
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        val x = offsetX.value
                        val y = offsetY.value
                        when {
                            -y > heightPx * 0.2f && -y > abs(x) -> fling(FAV)
                            abs(x) > widthPx * 0.3f -> fling(if (x < 0) DELETE else KEEP)
                            else -> scope.launch {
                                launch { offsetX.animateTo(0f, spring()) }
                                launch { offsetY.animateTo(0f, spring()) }
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            launch { offsetX.animateTo(0f, spring()) }
                            launch { offsetY.animateTo(0f, spring()) }
                        }
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        if (!decided) {
                            scope.launch {
                                offsetX.snapTo(offsetX.value + drag.x)
                                offsetY.snapTo((offsetY.value + drag.y).coerceAtMost(heightPx * 0.12f))
                            }
                        }
                    },
                )
            },
    ) {
        if (item.isVideo) VideoContent(item) else ZoomableImage(item)

        if (favMode && py > 0f) {
            Box(Modifier.fillMaxSize().background(ArgoColors.Primary.copy(alpha = 0.2f * py)))
            SwipeLabel("★ PREFERITA", ArgoColors.Primary, py, Alignment.TopCenter)
        } else if (px != 0f) {
            val tint = if (px < 0) ArgoColors.Delete else ArgoColors.Keep
            Box(Modifier.fillMaxSize().background(tint.copy(alpha = 0.22f * abs(px))))
            if (px < 0) SwipeLabel("ELIMINA", ArgoColors.Delete, -px, Alignment.TopEnd)
            else SwipeLabel("TIENI", ArgoColors.Keep, px, Alignment.TopStart)
        }
    }
}

@Composable
private fun BoxScope.SwipeLabel(text: String, color: Color, alpha: Float, align: Alignment) {
    Box(
        Modifier
            .align(align)
            .padding(20.dp)
            .graphicsLayer { this.alpha = alpha }
            .border(3.dp, color, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text, color = color, fontWeight = FontWeight.Black, fontSize = 22.sp)
    }
}

/** Foto con zoom a pizzico e doppio tocco. Da ingrandita, il trascinamento sposta l'immagine invece di fare swipe. */
@Composable
private fun ZoomableImage(item: MediaFile) {
    var scale by remember { mutableFloatStateOf(1f) }
    var tx by remember { mutableFloatStateOf(0f) }
    var ty by remember { mutableFloatStateOf(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun clamp() {
        val mx = size.width * (scale - 1f) / 2f
        val my = size.height * (scale - 1f) / 2f
        tx = tx.coerceIn(-mx, mx)
        ty = ty.coerceIn(-my, my)
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        tx = 0f
                        ty = 0f
                    } else {
                        scale = 2.5f
                    }
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            if (scale > 1f) {
                                tx += pan.x
                                ty += pan.y
                            } else {
                                tx = 0f
                                ty = 0f
                            }
                            clamp()
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = tx
                    translationY = ty
                },
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoContent(item: MediaFile) {
    val context = LocalContext.current
    val lifecycle = (context as ComponentActivity).lifecycle
    val playerState = remember { mutableStateOf<ExoPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            playerState.value?.release()
            playerState.value = null
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                playerState.value?.pause()
                playing = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = item.uri,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        playerState.value?.let { p ->
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        player = p
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!playing) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = "Riproduci",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(76.dp)
                    .background(Color(0x66000000), CircleShape)
                    .padding(12.dp),
            )
        }
        // Livello trasparente: tocco = play/pausa (il trascinamento resta allo swipe).
        Box(
            Modifier
                .fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    val p = playerState.value
                    if (p == null) {
                        val created = ExoPlayer.Builder(context).build().apply {
                            setMediaItem(androidx.media3.common.MediaItem.fromUri(item.uri))
                            repeatMode = Player.REPEAT_MODE_ONE
                            prepare()
                            playWhenReady = true
                        }
                        playerState.value = created
                        playing = true
                    } else {
                        p.playWhenReady = !p.playWhenReady
                        playing = p.playWhenReady
                    }
                }
        )
    }
}

// ---------------------------------------------------------------- revisione

@Composable
private fun ReviewScreen(vm: MainViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val list = vm.marked
    val bytes = list.sumOf { it.size }
    var confirmPermanent by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") }
            Column {
                Text("Da eliminare", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "${list.size} elementi · ${formatSize(bytes)} · tocca una miniatura per tenerla",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (list.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Niente da eliminare.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(list, key = { it.id }) { item ->
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { vm.keep(item) }
                    ) {
                        AsyncImage(
                            model = item.uri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (item.isVideo) {
                            Text(
                                "▶ " + formatDuration(item.durationMs),
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(4.dp)
                                    .background(Color(0x99000000), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp),
                                color = Color.White,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }

        Column(Modifier.padding(16.dp)) {
            Button(
                onClick = { vm.startDelete(false) },
                enabled = list.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Sposta nel cestino (recuperabili per 30 giorni)") }
            OutlinedButton(
                onClick = { confirmPermanent = true },
                enabled = list.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("Elimina definitivamente", color = ArgoColors.Delete) }
        }
    }

    if (confirmPermanent) {
        AlertDialog(
            onDismissRequest = { confirmPermanent = false },
            title = { Text("Eliminare definitivamente?") },
            text = { Text("${list.size} elementi verranno cancellati senza possibilità di recupero.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmPermanent = false
                    vm.startDelete(true)
                }) { Text("Elimina", color = ArgoColors.Delete) }
            },
            dismissButton = { TextButton(onClick = { confirmPermanent = false }) { Text("Annulla") } },
        )
    }
}
