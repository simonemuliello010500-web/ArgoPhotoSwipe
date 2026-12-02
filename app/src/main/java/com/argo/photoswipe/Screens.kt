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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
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

private fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

private fun hasMediaPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED

private class SwipeCmd(val delete: Boolean)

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

    LaunchedEffect(granted) { if (granted) vm.load() }

    val pendingIntent = vm.deleteIntent
    LaunchedEffect(pendingIntent) {
        if (pendingIntent != null) deleteLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
    }

    var showReview by rememberSaveable { mutableStateOf(false) }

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
            showReview -> ReviewScreen(vm = vm, onBack = { showReview = false })
            else -> SwipeScreen(vm = vm, onReview = { showReview = true })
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
private fun SwipeScreen(vm: MainViewModel, onReview: () -> Unit) {
    val queue = vm.queue
    val current = queue.firstOrNull()
    val total = vm.allItems.size
    val markedCount = vm.marked.size
    var cmd by remember { mutableStateOf<SwipeCmd?>(null) }

    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ArgoPhotoSwipe", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "${queue.size} da valutare su $total",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = vm::toggleOrder) { Text(if (vm.newestFirst) "Recenti ↓" else "Vecchie ↑") }
        }

        LinearProgressIndicator(
            progress = { if (total == 0) 0f else (total - queue.size).toFloat() / total },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )

        FilledTonalButton(onClick = onReview, enabled = markedCount > 0, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Delete, contentDescription = null, Modifier.size(18.dp))
            Text("  Rivedi ed elimina ($markedCount)")
        }

        Box(
            Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                vm.loading -> CircularProgressIndicator()
                total == 0 -> Text("Nessuna foto o video trovati.", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        onDecision = { delete ->
                            cmd = null
                            vm.swipe(current, delete)
                        },
                        modifier = Modifier.fillMaxHeight().widthIn(max = 600.dp).fillMaxWidth(),
                    )
                }
            }
        }

        if (current != null) {
            val meta = buildString {
                append(dateFormat.format(Date(current.dateMillis)))
                append(" · ").append(formatSize(current.size))
                if (current.isVideo) append(" · ").append(formatDuration(current.durationMs))
            }
            Text(current.name, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledIconButton(
                onClick = { if (cmd == null) cmd = SwipeCmd(true) },
                enabled = current != null,
                modifier = Modifier.size(68.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = ArgoColors.Delete),
            ) { Icon(Icons.Default.Close, "Elimina", Modifier.size(32.dp), tint = Color.White) }

            FilledTonalButton(onClick = vm::undo, enabled = vm.canUndo) { Text("↶ Annulla") }

            FilledIconButton(
                onClick = { if (cmd == null) cmd = SwipeCmd(false) },
                enabled = current != null,
                modifier = Modifier.size(68.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = ArgoColors.Keep),
            ) { Icon(Icons.Default.Check, "Tieni", Modifier.size(32.dp), tint = Color.White) }
        }
    }
}

@Composable
private fun SwipeCard(
    item: MediaFile,
    cmd: SwipeCmd?,
    onDecision: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    var decided by remember { mutableStateOf(false) }
    val decisionCallback by rememberUpdatedState(onDecision)

    fun fling(delete: Boolean) {
        if (decided) return
        decided = true
        scope.launch {
            offsetX.animateTo(if (delete) -widthPx * 1.5f else widthPx * 1.5f, tween(220))
            decisionCallback(delete)
        }
    }

    LaunchedEffect(cmd) { if (cmd != null) fling(cmd.delete) }

    val progress = (offsetX.value / (widthPx * 0.3f)).coerceIn(-1f, 1f)

    Box(
        modifier
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
            .graphicsLayer { rotationZ = offsetX.value / widthPx * 12f }
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val x = offsetX.value
                        if (abs(x) > widthPx * 0.3f) fling(x < 0)
                        else scope.launch { offsetX.animateTo(0f, spring()) }
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f, spring()) } },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        if (!decided) scope.launch { offsetX.snapTo(offsetX.value + dx) }
                    },
                )
            },
    ) {
        if (item.isVideo) {
            VideoContent(item)
        } else {
            AsyncImage(
                model = item.uri,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (progress != 0f) {
            val tint = if (progress < 0) ArgoColors.Delete else ArgoColors.Keep
            Box(Modifier.fillMaxSize().background(tint.copy(alpha = 0.22f * abs(progress))))
            if (progress < 0) SwipeLabel("ELIMINA", ArgoColors.Delete, -progress, Alignment.TopEnd)
            else SwipeLabel("TIENI", ArgoColors.Keep, progress, Alignment.TopStart)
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
