package com.argo.photoswipe

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage

// ---------------------------------------------------------------- statistiche e promemoria

@Composable
fun StatsScreen(vm: MainViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.setReminder(true, vm.reminderHour)
    }

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") }
            Text("Statistiche", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Spazio liberato", formatSize(vm.freedTotal), Modifier.weight(1f))
            StatTile("Elementi eliminati", "${vm.deletedTotal}", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Oggi", "${vm.todayCount} / ${vm.goal}", Modifier.weight(1f))
            StatTile("Giorni di fila", "${vm.streak}", Modifier.weight(1f))
        }
        LinearProgressIndicator(
            progress = { (vm.todayCount.toFloat() / vm.goal).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
        )

        Text("Obiettivo giornaliero", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { vm.changeGoal(vm.goal - 25) }) { Text("−25") }
            Text("${vm.goal} elementi al giorno", fontSize = 16.sp)
            OutlinedButton(onClick = { vm.changeGoal(vm.goal + 25) }) { Text("+25") }
        }

        Text("Promemoria", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ricordami di continuare", Modifier.weight(1f))
            Switch(
                checked = vm.reminderOn,
                onCheckedChange = { on ->
                    if (!on) {
                        vm.setReminder(false, vm.reminderHour)
                    } else if (Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        vm.setReminder(true, vm.reminderHour)
                    }
                },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { vm.setReminder(vm.reminderOn, (vm.reminderHour + 23) % 24) }) { Text("−1 h") }
            Text("Alle %02d:00".format(vm.reminderHour), fontSize = 16.sp)
            OutlinedButton(onClick = { vm.setReminder(vm.reminderOn, (vm.reminderHour + 1) % 24) }) { Text("+1 h") }
        }
        Text(
            "Il promemoria arriva solo se non hai ancora raggiunto l'obiettivo. È generato dal telefono: nessun server, nessuna rete.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(16.dp)
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- tenute e preferite

@Composable
fun RecentScreen(vm: MainViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var tab by rememberSaveable { mutableStateOf(0) }
    val list = if (tab == 0) vm.recentKept else vm.favorites

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") }
            Column {
                Text("Tenute e preferite", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Tocca una miniatura per rivalutarla",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Ultime tenute") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Preferite (${vm.favorites.size})") })
        }
        if (list.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    if (tab == 0) "Ancora nessuna foto tenuta." else "Nessuna preferita: trascina una foto verso l'alto.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(list, key = { it.id }) { item ->
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable {
                                vm.reconsider(item)
                                onBack()
                            }
                    ) {
                        AsyncImage(
                            model = item.uri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- doppioni e simili

@Composable
fun DuplicatesScreen(vm: MainViewModel, onBack: () -> Unit, onReview: () -> Unit) {
    BackHandler(onBack = onBack)
    val markedCount = vm.marked.size

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") }
            Text("Doppioni e simili", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        when {
            vm.dupScanning -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val (done, total) = vm.dupProgress
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Analisi $done di $total", Modifier.padding(top = 12.dp))
                Text(
                    "La prima volta può richiedere qualche minuto; le volte successive è molto più veloce. Resta nell'app.",
                    Modifier.padding(top = 8.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            !vm.dupDone -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Cerca foto identiche o quasi uguali, come gli scatti a raffica. L'analisi avviene sul telefono: nessuna foto viene inviata.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = vm::scanDuplicates, Modifier.padding(top = 20.dp)) { Text("Avvia analisi") }
            }
            vm.dupGroups.isEmpty() -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Nessun doppione trovato.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = vm::scanDuplicates) { Text("Ripeti analisi") }
            }
            else -> {
                val saving = vm.dupGroups.sumOf { it.reclaimable }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${vm.dupGroups.size} gruppi · fino a ${formatSize(saving)} liberabili",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = vm::markAllGroups) { Text("Segna tutti") }
                }
                Text(
                    "Di ogni gruppo si tiene la foto più pesante (★). Tocca una miniatura per cambiare idea.",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(vm.dupGroups, key = { it.items.first().id }) { g -> DupGroupCard(vm, g) }
                }
            }
        }

        if (markedCount > 0) {
            Button(onClick = onReview, Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Rivedi ed elimina ($markedCount)")
            }
        }
    }
}

@Composable
private fun DupGroupCard(vm: MainViewModel, g: DupGroup) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${g.items.size} simili · liberi ${formatSize(g.reclaimable)}",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
            )
            TextButton(onClick = { vm.markGroup(g) }) { Text("Tieni la migliore") }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(g.items, key = { it.id }) { m ->
                val d = vm.decisionOf(m.id)
                val borderColor = when {
                    d == DELETE -> ArgoColors.Delete
                    d == KEEP || d == FAV -> ArgoColors.Keep
                    else -> Color.Transparent
                }
                Column(Modifier.size(width = 128.dp, height = 168.dp)) {
                    Box(
                        Modifier
                            .size(128.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(3.dp, borderColor, RoundedCornerShape(10.dp))
                            .clickable { vm.toggleDup(m) }
                    ) {
                        AsyncImage(
                            model = m.uri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (m.id == g.best.id) {
                            Text(
                                "★",
                                Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                                    .background(Color(0x99000000), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp),
                                color = Color(0xFFFFD54F),
                            )
                        }
                        if (d == DELETE) {
                            Text(
                                "✕",
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .background(ArgoColors.Delete, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp),
                                color = Color.White,
                            )
                        }
                    }
                    Text(
                        "${formatSize(m.size)} · ${formatDate(m.dateMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
