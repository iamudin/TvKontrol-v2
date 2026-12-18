package com.tvkontrol.tv

import android.content.Context
import java.util.UUID

/** Small persistent store for the TV side. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("tvkontrol", Context.MODE_PRIVATE)

    val deviceId: String
        get() = p.getString("deviceId", null)
            ?: UUID.randomUUID().toString().replace("-", "").take(20)
                .also { p.edit().putString("deviceId", it).apply() }

    var usedMs: Long
        get() = p.getLong("usedMs", 0)
        set(v) = p.edit().putLong("usedMs", v).apply()

    var usedDate: String?
        get() = p.getString("usedDate", null)
        set(v) = p.edit().putString("usedDate", v).apply()

    var lastWakeAt: Long
        get() = p.getLong("lastWakeAt", 0)
        set(v) = p.edit().putLong("lastWakeAt", v).apply()

    var pairCode: String?
        get() = p.getString("pairCode", null)
        set(v) = p.edit().putString("pairCode", v).apply()

    var pairExpiresAt: Long
        get() = p.getLong("pairExpiresAt", 0)
        set(v) = p.edit().putLong("pairExpiresAt", v).apply()

    /** Current viewing session (server-time ms). sessionStart == 0 means no open session. */
    var sessionStart: Long
        get() = p.getLong("sessionStart", 0)
        set(v) = p.edit().putLong("sessionStart", v).apply()

    var sessionEnd: Long
        get() = p.getLong("sessionEnd", 0)
        set(v) = p.edit().putLong("sessionEnd", v).apply()

    var sessionKey: String?
        get() = p.getString("sessionKey", null)
        set(v) = p.edit().putString("sessionKey", v).apply()
}
