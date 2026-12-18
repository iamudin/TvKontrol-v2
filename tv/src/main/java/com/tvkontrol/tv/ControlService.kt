package com.tvkontrol.tv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Always-running service on the TV. It:
 *  - keeps a live connection to Firebase (works from any network),
 *  - applies the parent's settings (off / on, daily limit, sleep timer),
 *  - counts screen time and reports status back to the phone.
 */
class ControlService : Service() {

    companion object {
        const val ACTION_NEW_CODE = "com.tvkontrol.tv.NEW_CODE"
        private const val TICK_MS = 20_000L
        private const val SLEEP_DELAY_MS = 10_000L          // show the message briefly, then sleep
        private const val PAIR_CODE_TTL_MS = 10 * 60_000L
        private const val TIMER_GRACE_MS = 30 * 60_000L     // ignore timers that expired long ago
        private const val SESSION_GAP_MS = 90_000L          // longer silence = TV was off, start a new session
        private const val SESSION_KEEP_MS = 30L * 24 * 60 * 60_000L

        fun start(ctx: Context, action: String? = null) {
            val i = Intent(ctx, ControlService::class.java).setAction(action)
            ContextCompat.startForegroundService(ctx, i)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private val db by lazy { FirebaseDatabase.getInstance() }

    private lateinit var prefs: Prefs
    private lateinit var pm: PowerManager
    private lateinit var dpm: DevicePolicyManager
    private lateinit var admin: ComponentName
    private lateinit var overlay: BlockOverlay
    private lateinit var audio: AudioManager

    private var deviceRef: DatabaseReference? = null
    private var settings = TvSettings()
    private var serverOffset = 0L
    private var lastTick = SystemClock.elapsedRealtime()
    private var blockReason: String? = null
    private var sleepPending = false
    private var audioFocus: AudioFocusRequest? = null
    private var lastPushed: Map<String, Any?>? = null
    private var lastPushAt = 0L
    private var ready = false

    private val tick = object : Runnable {
        override fun run() {
            accumulate()
            evaluate()
            pushState()
            updateSession()
            handler.postDelayed(this, TICK_MS)
        }
    }

    private val sleepRunnable = Runnable {
        sleepPending = false
        if (blockReason != null && pm.isInteractive) goToSleep()
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            accumulate()
            if (i.action == Intent.ACTION_SCREEN_ON) evaluate(force = true)
            pushState(force = true)
            updateSession()
        }
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        pm = getSystemService(PowerManager::class.java)
        dpm = getSystemService(DevicePolicyManager::class.java)
        audio = getSystemService(AudioManager::class.java)
        admin = ComponentName(this, AdminReceiver::class.java)
        overlay = BlockOverlay(this)

        startAsForeground()
        ContextCompat.registerReceiver(
            this, screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch { connect() }
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_NEW_CODE && ready) scope.launch { newPairCode() }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screenReceiver) }
        overlay.hide()
        releaseAudio()
        scope.cancel()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("control", "TV Kontrol", NotificationManager.IMPORTANCE_MIN)
        )
        val n: Notification = NotificationCompat.Builder(this, "control")
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("TV Kontrol aktif")
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, n, type)
    }

    // ------------------------------------------------------------------ firebase

    private suspend fun connect() {
        try {
            val auth = FirebaseAuth.getInstance()
            val uid = auth.currentUser?.uid ?: auth.signInAnonymously().await().user!!.uid
            val ref = db.getReference("devices/${prefs.deviceId}")
            ref.child("tvUid").setValue(uid).await()
            deviceRef = ref

            db.getReference(".info/connected").addValueEventListener(listener { s ->
                val connected = s.getValue(Boolean::class.java) == true
                if (connected) {
                    ref.child("state/online").onDisconnect().setValue(false)
                    pushState(force = true)
                }
                TvStatus.ui.value = TvStatus.ui.value.copy(connected = connected, error = null)
            })
            db.getReference(".info/serverTimeOffset").addValueEventListener(listener { s ->
                serverOffset = s.getValue(Long::class.java) ?: 0L
            })
            ref.child("settings").addValueEventListener(listener { s ->
                settings = TvSettings.from(s)
                evaluate(force = true)
                pushState(force = true)
            })
            ref.child("command/wakeAt").addValueEventListener(listener { s ->
                val at = s.getValue(Long::class.java) ?: 0L
                if (at > prefs.lastWakeAt) {
                    prefs.lastWakeAt = at
                    wakeScreen()
                }
            })
            ref.child("owners").addValueEventListener(listener { s ->
                TvStatus.ui.value = TvStatus.ui.value.copy(owners = s.childrenCount.toInt())
            })

            ready = true
            updateSession()
            pruneSessions(ref)
            val code = prefs.pairCode
            if (code == null || prefs.pairExpiresAt < serverNow()) {
                newPairCode()
            } else {
                TvStatus.ui.value = TvStatus.ui.value.copy(pairCode = code, pairExpiresAt = prefs.pairExpiresAt)
            }
        } catch (e: Exception) {
            android.util.Log.e("TvKontrol", "connect failed", e)
            TvStatus.ui.value = TvStatus.ui.value.copy(
                connected = false,
                error = "Tidak bisa terhubung ke server. Mencoba lagi…\n(${e.javaClass.simpleName}: ${e.message})",
            )
            handler.postDelayed({ scope.launch { connect() } }, 30_000)
        }
    }

    private suspend fun newPairCode() {
        if (deviceRef == null) return
        prefs.pairCode?.let { old -> runCatching { db.getReference("pairCodes/$old").removeValue().await() } }
        repeat(5) {
            val code = (Random.nextInt(900_000) + 100_000).toString()
            val expiresAt = serverNow() + PAIR_CODE_TTL_MS
            try {
                db.getReference("pairCodes/$code")
                    .setValue(mapOf("deviceId" to prefs.deviceId, "expiresAt" to expiresAt))
                    .await()
                prefs.pairCode = code
                prefs.pairExpiresAt = expiresAt
                TvStatus.ui.value = TvStatus.ui.value.copy(pairCode = code, pairExpiresAt = expiresAt)
                return
            } catch (_: Exception) {
                // code taken by another TV, try another one
            }
        }
        TvStatus.ui.value = TvStatus.ui.value.copy(error = "Gagal membuat kode. Coba lagi.")
    }

    private fun pushState(force: Boolean = false) {
        val ref = deviceRef ?: return
        val data = mapOf<String, Any?>(
            "online" to true,
            "screenOn" to pm.isInteractive,
            "blocked" to (blockReason != null),
            "blockReason" to blockReason,
            "usedTodayMin" to (prefs.usedMs / 60_000L).toInt(),
            "date" to today(),
            "hasAdmin" to dpm.isAdminActive(admin),
            "hasOverlay" to Settings.canDrawOverlays(this),
            "model" to Build.MODEL,
        )
        val now = SystemClock.elapsedRealtime()
        if (!force && data == lastPushed && now - lastPushAt < 60_000) return
        lastPushed = data
        lastPushAt = now
        ref.child("state").updateChildren(data + ("lastSeen" to ServerValue.TIMESTAMP))
        TvStatus.ui.value = TvStatus.ui.value.copy(
            blockReason = blockReason,
            usedMin = (prefs.usedMs / 60_000L).toInt(),
        )
    }

    // ------------------------------------------------------------------ rules

    /** Adds the time since the last tick to today's watch time (only while the screen is on and unblocked). */
    private fun accumulate() {
        val now = SystemClock.elapsedRealtime()
        val delta = (now - lastTick).coerceIn(0L, 60_000L)
        lastTick = now
        rollDate()
        if (pm.isInteractive && blockReason == null) prefs.usedMs = prefs.usedMs + delta
    }

    private fun rollDate() {
        val t = today()
        if (prefs.usedDate != t) {
            prefs.usedDate = t
            prefs.usedMs = 0
        }
    }

    /** Decides whether the TV should be blocked right now, and why. */
    private fun evaluate(force: Boolean = false) {
        rollDate()
        val s = settings

        // Sleep timer: when it fires, it turns into a normal "off" that the parent must lift.
        if (s.sleepTimerEndAt > 0 && serverNow() >= s.sleepTimerEndAt) {
            val fresh = serverNow() - s.sleepTimerEndAt < TIMER_GRACE_MS
            val update = mutableMapOf<String, Any?>("sleepTimerEndAt" to 0)
            if (fresh) {
                update["manualOff"] = true
                update["offReason"] = "timer"
            }
            deviceRef?.child("settings")?.updateChildren(update)
            settings = s.copy(
                sleepTimerEndAt = 0,
                manualOff = s.manualOff || fresh,
                offReason = if (fresh) "timer" else s.offReason,
            )
        }

        val limitMs = settings.effectiveLimitMin(today()) * 60_000L
        val reason = when {
            settings.manualOff -> settings.offReason ?: "manual"
            limitMs > 0 && prefs.usedMs >= limitMs -> "limit"
            else -> null
        }
        if (reason != null) block(reason, force) else unblock()
    }

    private fun block(reason: String, force: Boolean) {
        val changed = reason != blockReason
        blockReason = reason
        if (changed || force || !overlay.isShowing) {
            overlay.show(title(reason), subtitle())
            pauseMedia()
            updateSession()
        }
        if (pm.isInteractive && !sleepPending) {
            sleepPending = true
            handler.postDelayed(sleepRunnable, SLEEP_DELAY_MS)
        }
    }

    private fun unblock() {
        if (blockReason == null && !overlay.isShowing) return
        blockReason = null
        overlay.hide()
        handler.removeCallbacks(sleepRunnable)
        sleepPending = false
        releaseAudio()
        updateSession()
    }

    // ------------------------------------------------------------------ viewing sessions

    /**
     * Records each period the TV was on and watchable (screen on, not blocked) under
     * devices/{id}/sessions/{key} = {start, end, ongoing}, so the phone can list them.
     */
    private fun updateSession() {
        val watching = pm.isInteractive && blockReason == null
        val now = serverNow()
        val start = prefs.sessionStart
        val recent = now - prefs.sessionEnd < SESSION_GAP_MS

        if (watching) {
            if (start != 0L && !recent) {
                // The TV was off (power cut / reboot) since we last saw it: close the old session.
                writeSession(ongoing = false)
                prefs.sessionStart = 0
            }
            if (prefs.sessionStart == 0L) {
                prefs.sessionStart = now
                prefs.sessionKey = null
            }
            prefs.sessionEnd = now
            writeSession(ongoing = true)
        } else if (start != 0L) {
            if (recent) prefs.sessionEnd = now
            if (writeSession(ongoing = false)) prefs.sessionStart = 0
        }
    }

    /** Returns false if not connected yet (the session stays open locally and is written later). */
    private fun writeSession(ongoing: Boolean): Boolean {
        val ref = deviceRef ?: return false
        val sessions = ref.child("sessions")
        val key = prefs.sessionKey ?: sessions.push().key!!.also { prefs.sessionKey = it }
        sessions.child(key).setValue(
            mapOf("start" to prefs.sessionStart, "end" to prefs.sessionEnd, "ongoing" to ongoing)
        )
        return true
    }

    /** Drops sessions older than 30 days. */
    private fun pruneSessions(ref: DatabaseReference) {
        scope.launch {
            runCatching {
                val cutoff = serverNow() - SESSION_KEEP_MS
                ref.child("sessions").orderByChild("start").endAt(cutoff.toDouble())
                    .get().await().children.forEach { it.ref.removeValue() }
            }
        }
    }

    // ------------------------------------------------------------------ device actions

    private fun goToSleep() {
        if (dpm.isAdminActive(admin)) {
            try { dpm.lockNow() } catch (_: SecurityException) { }
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        try {
            val wl = pm.newWakeLock(
                PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "tvkontrol:wake",
            )
            wl.acquire(5_000)
        } catch (_: Exception) { }
    }

    /** Taking audio focus makes YouTube, Netflix, etc. pause playback. */
    private fun pauseMedia() {
        if (audioFocus != null) return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            .setOnAudioFocusChangeListener { }
            .build()
        audio.requestAudioFocus(req)
        audioFocus = req
    }

    private fun releaseAudio() {
        audioFocus?.let { audio.abandonAudioFocusRequest(it) }
        audioFocus = null
    }

    // ------------------------------------------------------------------ helpers

    // The block screen deliberately looks like a network outage, whatever the reason.
    @Suppress("UNUSED_PARAMETER")
    private fun title(reason: String) = "Tidak ada koneksi internet"

    private fun subtitle() =
        "Periksa kabel jaringan atau router Wi-Fi Anda.\nMencoba menghubungkan kembali…"

    private fun serverNow() = System.currentTimeMillis() + serverOffset

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun listener(onData: (DataSnapshot) -> Unit) = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) = onData(snapshot)
        override fun onCancelled(error: DatabaseError) {}
    }
}
