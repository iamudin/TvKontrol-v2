package com.tvkontrol.tv

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

/** Setup screen on the TV: shows the pairing code and the permissions the app needs. */
class TvMainActivity : ComponentActivity() {

    private var hasAdmin by mutableStateOf(false)
    private var hasOverlay by mutableStateOf(false)
    private var setupHint by mutableStateOf<String?>(null)

    private val admin by lazy { ComponentName(this, AdminReceiver::class.java) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ControlService.start(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF81C784))) {
                val ui by TvStatus.ui.collectAsStateWithLifecycle()
                TvScreen(
                    ui = ui,
                    hasAdmin = hasAdmin,
                    hasOverlay = hasOverlay,
                    setupHint = setupHint,
                    onNewCode = { ControlService.start(this, ControlService.ACTION_NEW_CODE) },
                    onAdmin = ::requestAdmin,
                    onOverlay = ::requestOverlay,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasAdmin = getSystemService(DevicePolicyManager::class.java).isAdminActive(admin)
        hasOverlay = Settings.canDrawOverlays(this)
    }

    private fun requestAdmin() {
        val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_explanation))
        try {
            startActivity(i)
        } catch (_: Exception) {
            setupHint = "TV ini tidak punya menu izin admin. Aktifkan lewat adb:\n" +
                "adb shell dpm set-active-admin $packageName/.AdminReceiver"
        }
    }

    private fun requestOverlay() {
        val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        try {
            startActivity(i)
        } catch (_: Exception) {
            setupHint = "TV ini tidak punya menu izin tampil di atas aplikasi. Aktifkan lewat adb:\n" +
                "adb shell appops set $packageName SYSTEM_ALERT_WINDOW allow"
        }
    }
}

@Composable
private fun TvScreen(
    ui: TvUi,
    hasAdmin: Boolean,
    hasOverlay: Boolean,
    setupHint: String?,
    onNewCode: () -> Unit,
    onAdmin: () -> Unit,
    onOverlay: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Row(
        Modifier.fillMaxSize().background(Color(0xFF101410)).padding(56.dp),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
    ) {
        // Left: pairing code
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("📺 TV Kontrol", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Ketik kode ini di aplikasi TV Kontrol di HP:", fontSize = 20.sp, color = Color.LightGray)
            val code = ui.pairCode
            val left = ui.pairExpiresAt - now
            Text(
                if (code == null) "······" else code.chunked(3).joinToString(" "),
                fontSize = 96.sp,
                fontWeight = FontWeight.Bold,
                color = if (code != null && left > 0) Color.White else Color.Gray,
                letterSpacing = 6.sp,
            )
            Text(
                when {
                    code == null -> "Menyiapkan kode…"
                    left > 0 -> "Berlaku ${left / 60_000 + 1} menit lagi"
                    else -> "Kode kedaluwarsa — buat kode baru"
                },
                fontSize = 18.sp,
                color = Color.LightGray,
            )
            Button(onClick = onNewCode, modifier = Modifier.focusRequester(focus)) {
                Text("Buat kode baru", fontSize = 18.sp)
            }
        }

        // Right: status & permissions
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            InfoRow("Server", if (ui.connected) "Terhubung ✓" else "Menghubungkan…")
            InfoRow("HP terhubung", "${ui.owners}")
            InfoRow("Ditonton hari ini", "${ui.usedMin} menit")
            if (ui.blockReason != null) InfoRow("Status", "Diblokir (${ui.blockReason})")
            PermRow("Izin mematikan layar", hasAdmin, onAdmin)
            PermRow("Izin layar kunci", hasOverlay, onOverlay)
            ui.error?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 16.sp) }
            setupHint?.let { Text(it, color = Color(0xFFFFE082), fontSize = 16.sp) }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = Color.LightGray, fontSize = 20.sp, modifier = Modifier.weight(1f))
        Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PermRow(label: String, granted: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.LightGray, fontSize = 20.sp, modifier = Modifier.weight(1f))
        if (granted) {
            Text("Aktif ✓", color = Color(0xFF81C784), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        } else {
            OutlinedButton(onClick = onClick) { Text("Aktifkan") }
        }
    }
}
