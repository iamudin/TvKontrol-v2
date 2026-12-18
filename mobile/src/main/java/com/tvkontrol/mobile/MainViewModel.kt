package com.tvkontrol.mobile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = TvStore(app)

    val tvs = MutableStateFlow(store.load())
    val selectedId = MutableStateFlow(tvs.value.firstOrNull()?.id)
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    private val signedIn = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            runCatching { Repo.uid() }
                .onSuccess { signedIn.value = true }
                .onFailure { message.value = "Tidak bisa terhubung. Periksa koneksi internet HP." }
        }
    }

    /** null = still loading. */
    val state: StateFlow<TvState?> = combine(signedIn, selectedId) { ok, id -> if (ok) id else null }
        .flatMapLatest { id -> if (id == null) flowOf(null) else Repo.observe(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val serverOffset: StateFlow<Long> = signedIn
        .flatMapLatest { if (it) Repo.serverOffset() else flowOf(0L) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    fun select(id: String) { selectedId.value = id }

    fun pair(code: String, name: String, onDone: () -> Unit) = run {
        val id = Repo.pair(code.trim())
        store.add(SavedTv(id, name.trim().ifBlank { "TV" }))
        tvs.value = store.load()
        selectedId.value = id
        message.value = "TV berhasil terhubung 🎉"
        onDone()
    }

    fun togglePower() = withTv { id, s ->
        if (s.isOn) {
            Repo.turnOff(id)
        } else {
            // If the daily limit is what's blocking the TV, turning it on grants 30 extra minutes today.
            if (s.blockReason == "limit" && s.date != null) {
                val current = if (s.extraDate == s.date) s.extraMin else 0
                Repo.turnOn(id, current + 30, s.date)
            } else {
                Repo.turnOn(id)
            }
            if (!s.online) message.value =
                "TV sedang offline. Perintah dijalankan saat TV tersambung lagi."
        }
    }

    fun setLimit(minutes: Int) = withTv { id, _ -> Repo.setDailyLimit(id, minutes) }

    fun addExtra30() = withTv { id, s ->
        val date = s.date ?: return@withTv
        val current = if (s.extraDate == date) s.extraMin else 0
        Repo.setExtra(id, current + 30, date)
        message.value = "Ditambah 30 menit untuk hari ini"
    }

    fun setTimer(minutes: Int) = withTv { id, _ ->
        val endAt = System.currentTimeMillis() + serverOffset.value + minutes * 60_000L
        Repo.setSleepTimer(id, endAt)
    }

    fun cancelTimer() = withTv { id, _ -> Repo.setSleepTimer(id, 0) }

    fun removeSelected() = run {
        val id = selectedId.value ?: return@run
        runCatching { Repo.unpair(id) }
        store.remove(id)
        tvs.value = store.load()
        selectedId.value = tvs.value.firstOrNull()?.id
    }

    private fun withTv(block: suspend (String, TvState) -> Unit) = run {
        val id = selectedId.value ?: return@run
        val s = state.value ?: return@run
        block(id, s)
    }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            busy.value = true
            try {
                block()
            } catch (e: Exception) {
                message.value = e.message ?: "Terjadi kesalahan, coba lagi."
            } finally {
                busy.value = false
            }
        }
    }
}
