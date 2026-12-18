package com.tvkontrol.tv

import com.google.firebase.database.DataSnapshot
import kotlinx.coroutines.flow.MutableStateFlow

/** Settings written by the parent's phone (devices/{id}/settings). */
data class TvSettings(
    val manualOff: Boolean = false,
    val offReason: String? = null,
    val dailyLimitMin: Int = 0,
    val extraMin: Int = 0,
    val extraDate: String? = null,
    val sleepTimerEndAt: Long = 0,
) {
    fun effectiveLimitMin(today: String): Int =
        if (dailyLimitMin <= 0) 0 else dailyLimitMin + if (extraDate == today) extraMin else 0

    companion object {
        fun from(s: DataSnapshot) = TvSettings(
            manualOff = s.child("manualOff").getValue(Boolean::class.java) ?: false,
            offReason = s.child("offReason").getValue(String::class.java),
            dailyLimitMin = (s.child("dailyLimitMin").getValue(Long::class.java) ?: 0L).toInt(),
            extraMin = (s.child("extraMin").getValue(Long::class.java) ?: 0L).toInt(),
            extraDate = s.child("extraDate").getValue(String::class.java),
            sleepTimerEndAt = s.child("sleepTimerEndAt").getValue(Long::class.java) ?: 0L,
        )
    }
}

/** What the TV's own setup screen shows. */
data class TvUi(
    val connected: Boolean = false,
    val pairCode: String? = null,
    val pairExpiresAt: Long = 0,
    val owners: Int = 0,
    val blockReason: String? = null,
    val usedMin: Int = 0,
    val error: String? = null,
)

object TvStatus {
    val ui = MutableStateFlow(TvUi())
}
