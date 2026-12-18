package com.tvkontrol.mobile.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tvkontrol.mobile.MainViewModel
import com.tvkontrol.mobile.Session
import com.tvkontrol.mobile.TvState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun App(vm: MainViewModel) {
    val tvs by vm.tvs.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(msg) {
        msg?.let { snackbar.showSnackbar(it); vm.message.value = null }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (tvs.isEmpty() || adding) {
                PairScreen(vm, canGoBack = tvs.isNotEmpty(), onDone = { adding = false })
            } else {
                ControlScreen(vm, onAdd = { adding = true })
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Pairing
// ---------------------------------------------------------------------------

@Composable
private fun PairScreen(vm: MainViewModel, canGoBack: Boolean, onDone: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (canGoBack) {
            TextButton(onClick = onDone, modifier = Modifier.align(Alignment.Start)) { Text("← Kembali") }
        } else {
            Spacer(Modifier.height(40.dp))
        }
        Text("📺", fontSize = 64.sp)
        Text("Hubungkan TV", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Buka aplikasi TV Kontrol di Google TV,\nlalu ketik 6 angka yang muncul di layar.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.filter(Char::isDigit).take(6) },
            label = { Text("Kode dari TV") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            textStyle = LocalTextStyle.current.copy(
                fontSize = 30.sp, letterSpacing = 8.sp, textAlign = TextAlign.Center,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(30) },
            label = { Text("Nama TV (contoh: TV Ruang Tamu)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { vm.pair(code, name, onDone) },
            enabled = code.length == 6 && !busy,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Text(if (busy) "Menghubungkan…" else "Hubungkan", fontSize = 18.sp)
        }
    }
}

// ---------------------------------------------------------------------------
// Main control screen
// ---------------------------------------------------------------------------

@Composable
private fun ControlScreen(vm: MainViewModel, onAdd: () -> Unit) {
    val tvs by vm.tvs.collectAsStateWithLifecycle()
    val selectedId by vm.selectedId.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val offset by vm.serverOffset.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var confirmRemove by remember { mutableStateOf(false) }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { now = System.currentTimeMillis(); delay(1_000) }
    }

    val tvName = tvs.firstOrNull { it.id == selectedId }?.name ?: "TV"

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "TV Kontrol",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onAdd) { Icon(Icons.Filled.Add, contentDescription = "Tambah TV") }
        }

        if (tvs.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tvs.forEach { tv ->
                    FilterChip(
                        selected = tv.id == selectedId,
                        onClick = { vm.select(tv.id) },
                        label = { Text(tv.name) },
                    )
                }
            }
        }

        val s = state
        when {
            s == null -> {
                Spacer(Modifier.height(80.dp))
                CircularProgressIndicator()
            }
            s.denied -> {
                Spacer(Modifier.height(60.dp))
                Text("HP ini belum terhubung (lagi) ke $tvName.", textAlign = TextAlign.Center)
                Button(onClick = onAdd) { Text("Hubungkan ulang") }
            }
            else -> {
                Text(tvName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                StatusLine(s)
                PowerButton(s, enabled = !busy, onClick = vm::togglePower)
                LimitCard(s, vm)
                TimerCard(s, serverNow = now + offset, vm = vm)
                HistoryCard(s, serverNow = now + offset)
                if (s.online && (!s.hasAdmin || !s.hasOverlay)) PermissionHint(s)
            }
        }

        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { confirmRemove = true }) {
            Text("Hapus $tvName dari HP ini", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Hapus $tvName?") },
            text = { Text("HP ini tidak bisa mengontrol TV tersebut lagi sampai dihubungkan ulang.") },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; vm.removeSelected() }) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Batal") } },
        )
    }
}

@Composable
private fun StatusLine(s: TvState) {
    val (text, color) = when {
        !s.online -> "⚪  Offline — TV mati total / tanpa internet" to MaterialTheme.colorScheme.onSurfaceVariant
        s.blocked -> "🔒  ${reasonText(s.blockReason)}" to WarnRed
        !s.screenOn -> "🌙  Standby (layar mati)" to MaterialTheme.colorScheme.onSurfaceVariant
        else -> "🟢  Menyala" to OnGreen
    }
    Text(text, color = color, fontWeight = FontWeight.Medium)
}

private fun reasonText(r: String?) = when (r) {
    "timer" -> "Dimatikan oleh timer"
    "limit" -> "Batas nonton hari ini habis"
    else -> "Dimatikan dari HP"
}

@Composable
private fun PowerButton(s: TvState, enabled: Boolean, onClick: () -> Unit) {
    val on = s.isOn
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (on) OnGreen else OffGray,
        shadowElevation = 10.dp,
        modifier = Modifier.padding(top = 8.dp).size(190.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Filled.PowerSettingsNew,
                contentDescription = if (on) "Matikan TV" else "Hidupkan TV",
                tint = Color.White,
                modifier = Modifier.size(96.dp),
            )
        }
    }
    Text(
        when {
            on -> "Ketuk untuk MATIKAN"
            s.blockReason == "limit" -> "Ketuk untuk HIDUPKAN (+30 menit)"
            else -> "Ketuk untuk HIDUPKAN"
        },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun LimitCard(s: TvState, vm: MainViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("⏳  Batas nonton per hari", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val limit = s.effectiveLimitMin
            if (limit > 0) {
                Text("${fmtMin(s.usedTodayMin)} dari ${fmtMin(limit)} sudah dipakai hari ini")
                LinearProgressIndicator(
                    progress = { (s.usedTodayMin.toFloat() / limit).coerceIn(0f, 1f) },
                    color = if (s.usedTodayMin >= limit) WarnRed else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().height(10.dp),
                )
            } else {
                Text("Hari ini sudah ditonton ${fmtMin(s.usedTodayMin)} · tanpa batas")
            }
            ChipRow(
                options = listOf(0 to "Tanpa batas", 60 to "1 jam", 120 to "2 jam", 180 to "3 jam", 240 to "4 jam"),
                selected = s.dailyLimitMin,
                onPick = vm::setLimit,
            )
            if (s.dailyLimitMin > 0) {
                OutlinedButton(onClick = vm::addExtra30, modifier = Modifier.fillMaxWidth()) {
                    Text("+30 menit untuk hari ini")
                }
            }
        }
    }
}

@Composable
private fun TimerCard(s: TvState, serverNow: Long, vm: MainViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("⏰  Timer matikan TV", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val remaining = s.sleepTimerEndAt - serverNow
            if (s.sleepTimerEndAt > 0 && remaining > 0) {
                Text(
                    "TV mati dalam ${fmtCountdown(remaining)}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                OutlinedButton(onClick = vm::cancelTimer, modifier = Modifier.fillMaxWidth()) {
                    Text("Batalkan timer")
                }
            } else {
                Text("Pilih kapan TV otomatis mati:", color = MaterialTheme.colorScheme.onSurfaceVariant)
                ChipRow(
                    options = listOf(15 to "15 mnt", 30 to "30 mnt", 60 to "1 jam", 120 to "2 jam"),
                    selected = -1,
                    onPick = vm::setTimer,
                )
            }
        }
    }
}

@Composable
private fun PermissionHint(s: TvState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("⚠️  Pengaturan TV belum lengkap", fontWeight = FontWeight.Bold)
            Text(
                buildString {
                    if (!s.hasAdmin) append("• Izin \"mematikan layar\" belum aktif — TV hanya akan menampilkan layar kunci.\n")
                    if (!s.hasOverlay) append("• Izin \"layar kunci\" belum aktif — TV belum bisa memblokir tontonan.\n")
                    append("Buka aplikasi TV Kontrol di TV untuk mengaktifkannya.")
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ChipRow(options: List<Pair<Int, String>>, selected: Int, onPick: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { onPick(value) }, label = { Text(label) })
        }
    }
}

private fun fmtMin(min: Int): String =
    if (min >= 60) "${min / 60} jam" + (if (min % 60 > 0) " ${min % 60} mnt" else "") else "$min mnt"

private fun fmtCountdown(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

// ---------------------------------------------------------------------------
// Viewing history
// ---------------------------------------------------------------------------

private val ID = Locale("id", "ID")

@Composable
private fun HistoryCard(s: TvState, serverNow: Long) {
    var showAll by rememberSaveable { mutableStateOf(false) }

    // A session is only "live" while the TV is actually reachable.
    val sessions = s.sessions
        .map { if (it.ongoing && !s.online) it.copy(ongoing = false) else it }
        .filter { it.ongoing || it.end - it.start >= 60_000 }
    val shown = if (showAll) sessions else sessions.take(15)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("📋  Riwayat TV menyala", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (sessions.isEmpty()) {
                Text("Belum ada catatan.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }

            fun durationOf(x: Session) = (if (x.ongoing) serverNow else x.end) - x.start
            shown.groupBy { dayKey(it.start) }.forEach { (_, day) ->
                val total = sessions.filter { dayKey(it.start) == dayKey(day.first().start) }.sumOf(::durationOf)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(dayLabel(day.first().start, serverNow), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("Total ${fmtDuration(total)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                day.forEach { x ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${clock(x.start)} – " + if (x.ongoing) "sekarang" else clock(x.end),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            fmtDuration(durationOf(x)),
                            fontWeight = FontWeight.Medium,
                            color = if (x.ongoing) OnGreen else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            if (sessions.size > shown.size) {
                TextButton(onClick = { showAll = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Tampilkan semua (${sessions.size})")
                }
            }
            Text(
                "Disimpan 30 hari terakhir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun clock(ms: Long) = SimpleDateFormat("HH:mm", ID).format(Date(ms))

private fun dayKey(ms: Long) = SimpleDateFormat("yyyy-MM-dd", ID).format(Date(ms))

private fun dayLabel(ms: Long, now: Long): String {
    val yesterday = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
    return when (dayKey(ms)) {
        dayKey(now) -> "Hari ini"
        dayKey(yesterday) -> "Kemarin"
        else -> SimpleDateFormat("EEEE, d MMM", ID).format(Date(ms))
    }
}

private fun fmtDuration(ms: Long): String {
    val min = (ms / 60_000).toInt().coerceAtLeast(0)
    return if (min < 1) "< 1 mnt" else fmtMin(min)
}
