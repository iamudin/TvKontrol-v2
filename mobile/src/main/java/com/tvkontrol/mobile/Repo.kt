package com.tvkontrol.mobile

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** One period the TV was on and watchable (server-time ms). */
data class Session(val start: Long, val end: Long, val ongoing: Boolean)

/** Snapshot of one TV as seen by the phone. */
data class TvState(
    val denied: Boolean = false,
    // reported by the TV
    val online: Boolean = false,
    val screenOn: Boolean = false,
    val blocked: Boolean = false,
    val blockReason: String? = null,   // "manual" | "timer" | "limit"
    val usedTodayMin: Int = 0,
    val date: String? = null,          // TV's local date, yyyy-MM-dd
    val hasAdmin: Boolean = false,
    val hasOverlay: Boolean = false,
    val model: String? = null,
    // settings written by the phone
    val manualOff: Boolean = false,
    val dailyLimitMin: Int = 0,
    val extraMin: Int = 0,
    val extraDate: String? = null,
    val sleepTimerEndAt: Long = 0,
    // viewing history, newest first
    val sessions: List<Session> = emptyList(),
) {
    val isOn: Boolean get() = online && screenOn && !blocked

    val effectiveLimitMin: Int
        get() = if (dailyLimitMin <= 0) 0
        else dailyLimitMin + if (extraDate != null && extraDate == date) extraMin else 0
}

/** All Firebase access for the phone app. */
object Repo {
    private val db by lazy { FirebaseDatabase.getInstance() }
    private val auth by lazy { FirebaseAuth.getInstance() }

    suspend fun uid(): String =
        auth.currentUser?.uid ?: auth.signInAnonymously().await().user!!.uid

    /** Pairs this phone with the TV that shows [code]. Returns the TV's deviceId. */
    suspend fun pair(code: String): String {
        val uid = uid()
        val snap = db.getReference("pairCodes/$code").get().await()
        val deviceId = snap.child("deviceId").getValue(String::class.java)
            ?: throw IllegalStateException("Kode tidak ditemukan. Cek lagi angka di layar TV.")
        try {
            // The security rules check that the code is still valid for this TV.
            db.getReference("devices/$deviceId/owners/$uid").setValue(code).await()
        } catch (e: Exception) {
            throw IllegalStateException("Kode sudah kedaluwarsa. Tekan \"Buat kode baru\" di TV.")
        }
        return deviceId
    }

    fun observe(deviceId: String): Flow<TvState> = callbackFlow {
        val ref = db.getReference("devices/$deviceId")
        val listener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { trySend(parse(s)) }
            override fun onCancelled(error: DatabaseError) { trySend(TvState(denied = true)) }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    /** Difference between the server clock and this phone's clock, in ms. */
    fun serverOffset(): Flow<Long> = callbackFlow {
        val ref = db.getReference(".info/serverTimeOffset")
        val listener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { trySend(s.getValue(Long::class.java) ?: 0L) }
            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    suspend fun turnOff(id: String) {
        db.getReference("devices/$id/settings")
            .updateChildren(mapOf("manualOff" to true, "offReason" to "manual")).await()
    }

    /** Unlocks the TV and asks it to wake its screen. Optionally grants extra minutes for today. */
    suspend fun turnOn(id: String, extraMin: Int? = null, extraDate: String? = null) {
        val m = mutableMapOf<String, Any?>(
            "settings/manualOff" to false,
            "settings/offReason" to null,
            "command/wakeAt" to ServerValue.TIMESTAMP,
        )
        if (extraMin != null && extraDate != null) {
            m["settings/extraMin"] = extraMin
            m["settings/extraDate"] = extraDate
        }
        db.getReference("devices/$id").updateChildren(m).await()
    }

    suspend fun setDailyLimit(id: String, minutes: Int) {
        db.getReference("devices/$id/settings/dailyLimitMin").setValue(minutes).await()
    }

    suspend fun setExtra(id: String, minutes: Int, date: String) {
        db.getReference("devices/$id/settings")
            .updateChildren(mapOf("extraMin" to minutes, "extraDate" to date)).await()
    }

    suspend fun setSleepTimer(id: String, endAt: Long) {
        db.getReference("devices/$id/settings/sleepTimerEndAt").setValue(endAt).await()
    }

    suspend fun unpair(id: String) {
        db.getReference("devices/$id/owners/${uid()}").removeValue().await()
    }

    private fun parse(s: DataSnapshot): TvState {
        val st = s.child("state")
        val se = s.child("settings")
        fun DataSnapshot.bool(k: String) = child(k).getValue(Boolean::class.java) ?: false
        fun DataSnapshot.long(k: String) = child(k).getValue(Long::class.java) ?: 0L
        fun DataSnapshot.str(k: String) = child(k).getValue(String::class.java)
        return TvState(
            online = st.bool("online"),
            screenOn = st.bool("screenOn"),
            blocked = st.bool("blocked"),
            blockReason = st.str("blockReason"),
            usedTodayMin = st.long("usedTodayMin").toInt(),
            date = st.str("date"),
            hasAdmin = st.bool("hasAdmin"),
            hasOverlay = st.bool("hasOverlay"),
            model = st.str("model"),
            manualOff = se.bool("manualOff"),
            dailyLimitMin = se.long("dailyLimitMin").toInt(),
            extraMin = se.long("extraMin").toInt(),
            extraDate = se.str("extraDate"),
            sleepTimerEndAt = se.long("sleepTimerEndAt"),
            sessions = s.child("sessions").children
                .map { Session(it.long("start"), it.long("end"), it.bool("ongoing")) }
                .filter { it.start > 0 }
                .sortedByDescending { it.start },
        )
    }
}
