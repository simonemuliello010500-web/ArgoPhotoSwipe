package com.argo.photoswipe

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

@Composable
private fun ScreenHeader(title: String, subtitle: String?, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") }
        Column {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- mesi

@Composable
fun MonthsScreen(vm: MainViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        ScreenHeader("Mesi", "Scegli un periodo e puliscilo un blocco alla volta", onBack)
        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                MonthRow(
                    label = "Tutti i mesi",
                    info = "${vm.allItems.size} elementi",
                    progress = 0f,
                    selected = vm.monthFilter == null,
                ) {
                    vm.changeMonthFilter(null)
                    onBack()
                }
            }
            items(vm.months, key = { it.key }) { m ->
                val done = m.total - m.pending
                MonthRow(
                    label = m.label,
                    info = if (m.pending == 0) "${m.total} elementi · completato" else "${m.pending} da valutare su ${m.total}",
                    progress = if (m.total == 0) 0f else done.toFloat() / m.total,
                    selected = vm.monthFilter == m.key,
                ) {
                    vm.changeMonthFilter(m.key)
                    onBack()
                }
            }
        }
    }
}

@Composable
private fun MonthRow(label: String, info: String, progress: Float, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                2.dp,
                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Text(label, fontWeight = FontWeight.Bold)
        Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (progress > 0f) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}

// ---------------------------------------------------------------- griglia con selezione multipla

@Composable
fun GridScreen(vm: MainViewModel, onBack: () -> Unit, onOpen: () -> Unit) {
    val selected = remember { mutableStateMapOf<Long, Boolean>() }
    BackHandler { if (selected.isNotEmpty()) selected.clear() else onBack() }
    val list = vm.queue

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (selected.isEmpty()) {
            ScreenHeader("Griglia", "${list.size} da valutare · tieni premuto per selezionare", onBack)
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("${selected.size} selezionate", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                TextButton(onClick = { selected.clear() }) { Text("Annulla") }
                OutlinedButton(onClick = {
                    vm.bulk(selected.keys.toList(), KEEP)
                    selected.clear()
                }) { Text("Tieni") }
                Button(onClick = {
                    vm.bulk(selected.keys.toList(), DELETE)
                    selected.clear()
                }) { Text("Elimina") }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(100.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(list, key = { it.id }) { item ->
                val isSel = selected.containsKey(item.id)
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .pointerInput(item.id) {
                            detectTapGestures(
                                onLongPress = {
                                    if (isSel) selected.remove(item.id) else selected[item.id] = true
                                },
                                onTap = {
                                    if (selected.isNotEmpty()) {
                                        if (isSel) selected.remove(item.id) else selected[item.id] = true
                                    } else {
                                        vm.focus(item)
                                        onOpen()
                                    }
                                },
                            )
                        }
                ) {
                    AsyncImage(
                        model = item.uri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (item.isVideo) {
                        Text(
                            "▶",
                            Modifier.align(Alignment.BottomStart).padding(4.dp),
                            color = Color.White,
                            fontSize = 12.sp,
                        )
                    }
                    if (isSel) {
                        Box(Modifier.fillMaxSize().background(ArgoColors.Primary.copy(alpha = 0.35f)))
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- foto scure o sfocate

@Composable
fun QualityScreen(vm: MainViewModel, onBack: () -> Unit, onReview: () -> Unit) {
    BackHandler(onBack = onBack)
    val selected = remember { mutableStateMapOf<Long, Boolean>() }
    val list = vm.qualityList

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        ScreenHeader("Foto scure o sfocate", "Candidate da controllare: decidi tu cosa eliminare", onBack)
        when {
            vm.qualScanning -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val (done, total) = vm.qualProgress
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Analisi $done di $total", Modifier.padding(top = 12.dp))
                Text(
                    "Resta nell'app: ci vuole qualche minuto la prima volta.",
                    Modifier.padding(top = 8.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            !vm.qualDone -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Cerca foto molto scure o poco nitide, spesso scatti inutili. L'analisi avviene sul telefono: nessuna foto viene inviata.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = vm::scanQuality, Modifier.padding(top = 20.dp)) { Text("Avvia analisi") }
            }
            list.isEmpty() -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Nessuna foto scura o sfocata da valutare.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = vm::scanQuality) { Text("Ripeti analisi") }
            }
            else -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${list.size} candidate", Modifier.weight(1f))
                    TextButton(onClick = {
                        if (selected.size == list.size) selected.clear() else list.forEach { selected[it.item.id] = true }
                    }) { Text(if (selected.size == list.size) "Deseleziona" else "Seleziona tutte") }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(110.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(list, key = { it.item.id }) { q ->
                        val isSel = selected.containsKey(q.item.id)
                        Box(
                            Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    3.dp,
                                    if (isSel) ArgoColors.Delete else Color.Transparent,
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable { if (isSel) selected.remove(q.item.id) else selected[q.item.id] = true }
                        ) {
                            AsyncImage(
                                model = q.item.uri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Text(
                                q.reason,
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(4.dp)
                                    .background(Color(0x99000000), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 5.dp),
                                color = Color.White,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            vm.bulk(selected.keys.toList(), DELETE)
                            selected.clear()
                        },
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Segna da eliminare (${selected.size})") }
                    if (vm.marked.isNotEmpty()) {
                        OutlinedButton(onClick = onReview, Modifier.fillMaxWidth()) {
                            Text("Rivedi ed elimina (${vm.marked.size})")
                        }
                    }
                }
            }
        }
    }
}
