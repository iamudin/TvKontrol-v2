# TV Kontrol — kontrol Google TV dari HP (beda jaringan pun bisa)

Dua aplikasi Android dalam satu proyek:

| Modul    | Dipasang di       | Fungsi                                                                 |
|----------|-------------------|------------------------------------------------------------------------|
| `mobile` | HP orang tua      | Tombol hidup/mati, batas nonton harian, timer matikan TV               |
| `tv`     | Google TV / Android TV | Menjalankan perintah, menghitung waktu nonton, mengunci layar      |

```
 HP (4G / WiFi mana saja)            Firebase Realtime Database            Google TV (WiFi rumah)
 ┌──────────────────────┐   tulis    ┌─────────────────────────┐   dengar  ┌────────────────────────┐
 │  aplikasi "mobile"   │ ─────────▶ │ devices/{id}/settings   │ ────────▶ │ ControlService         │
 │  (Jetpack Compose)   │ ◀───────── │ devices/{id}/state      │ ◀──────── │ (foreground service)   │
 └──────────────────────┘   status   └─────────────────────────┘   lapor   └────────────────────────┘
```

HP dan TV tidak perlu satu WiFi: keduanya hanya terhubung ke Firebase lewat internet.

---

## Tampilan HP (satu layar saja)

```
┌───────────────────────────────┐
│ TV Kontrol                  + │
│ [TV Ruang Tamu] [TV Kamar]    │  ← hanya muncul jika TV > 1
│                               │
│        TV Ruang Tamu          │
│        🟢 Menyala              │
│                               │
│          ╭───────╮            │
│          │   ⏻   │            │  ← tombol besar: hijau = menyala
│          ╰───────╯            │
│     Ketuk untuk MATIKAN       │
│                               │
│ ⏳ Batas nonton per hari       │
│ 45 mnt dari 2 jam dipakai     │
│ ████████░░░░░░░░░░░░          │
│ (Tanpa batas)(1 jam)(2 jam)…  │
│ [ +30 menit untuk hari ini ]  │
│                               │
│ ⏰ Timer matikan TV            │
│ (15 mnt)(30 mnt)(1 jam)(2 jam)│
└───────────────────────────────┘
```

* **Satu tombol** untuk hidup/mati.
* **Batas harian** cukup pilih chip. Jika batas habis, tombol berubah jadi "Hidupkan (+30 menit)".
* **Timer** cukup pilih chip. Saat berjalan, layar menampilkan hitung mundur dan tombol "Batalkan".
* Pairing: ketik 6 angka yang muncul di TV. Kode berlaku 10 menit.

## Cara kerja di TV

| Perintah dari HP | Yang terjadi di TV |
|------------------|--------------------|
| **Matikan** | Layar hitam "TV dimatikan dari HP" muncul di atas semua aplikasi, video dijeda, lalu 10 detik kemudian TV tidur (`lockNow`). Jika anak menyalakan TV dengan remote, layar kunci muncul lagi dan TV tidur lagi. |
| **Hidupkan** | Kunci dibuka dan layar TV dibangunkan (wake lock). |
| **Batas harian** | Waktu dihitung hanya saat layar menyala. Jika habis, TV terkunci sampai besok (reset tengah malam) atau sampai orang tua menambah waktu. |
| **Timer** | Saat waktunya tiba, TV dimatikan dan tetap terkunci sampai orang tua menekan Hidupkan. |

---

## ⚠️ Batasan yang perlu diketahui

1. **"Hidupkan" hanya bisa jika TV masih tersambung internet.** Saat standby ringan (layar mati, misalnya setelah dimatikan dari aplikasi), TV biasanya masih online, jadi bisa dibangunkan. Saat **standby dalam** atau dicabut listriknya, WiFi TV mati, sehingga **tidak ada aplikasi pihak ketiga yang bisa menyalakannya dari jaringan lain**. Status di HP akan tertulis "Offline". Supaya TV tetap online saat standby, cari pengaturan seperti *Settings → System → Power & Energy* → nonaktifkan "Energy saver", atau aktifkan *Network standby / Wake on WiFi* (namanya berbeda di tiap merek).
2. **Mematikan layar** butuh *izin admin perangkat*. Tanpa izin ini, TV hanya menampilkan layar kunci hitam dan menjeda video, tetapi layarnya tetap menyala.
3. **Layar kunci** butuh izin *tampil di atas aplikasi lain*. Beberapa Google TV menyembunyikan menu ini, jadi aktifkan lewat adb (lihat di bawah).
4. Anak yang paham teknis bisa mencoba *force stop* aplikasi. Izin admin mencegah aplikasi di-uninstall begitu saja, dan HP akan menampilkan "Offline" jika aplikasi TV berhenti, sehingga orang tua tahu.
5. Batas harian memakai tanggal di TV. Pastikan zona waktu TV benar (WIB).

---

## Langkah setup

### 1. Buat proyek Firebase (gratis)
1. Buka https://console.firebase.google.com → **Add project**.
2. **Build → Authentication → Sign-in method** → aktifkan **Anonymous**.
3. **Build → Realtime Database → Create database** (pilih region `asia-southeast1` agar cepat dari Indonesia).
4. Buka tab **Rules**, tempel isi `firebase/database.rules.json`, lalu klik **Publish**.
5. **Project settings → Your apps → Add app → Android**, dua kali:
   * package `com.tvkontrol.mobile` → unduh `google-services.json` → simpan ke `mobile/google-services.json`
   * package `com.tvkontrol.tv` → unduh `google-services.json` → simpan ke `tv/google-services.json`

### 2. Build
Buka folder ini di **Android Studio** (Ladybug atau lebih baru). Jika Android Studio meminta Gradle wrapper, setujui saja. Lalu:
* **Build → Build APK(s)**, atau
* lewat terminal: `./gradlew :mobile:assembleDebug :tv:assembleDebug`

Hasilnya:
* `mobile/build/outputs/apk/debug/mobile-debug.apk`
* `tv/build/outputs/apk/debug/tv-debug.apk`

### 2b. Build otomatis di GitHub (tanpa Android Studio)
1. Buat repo baru di GitHub (sebaiknya **Private**), lalu upload seluruh isi folder ini, termasuk folder `.github`.
2. Ubah `google-services.json` menjadi base64:
   * Windows (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("google-services.json")) | Set-Clipboard`
   * Mac/Linux: `base64 -w0 google-services.json` (di Mac: `base64 -i google-services.json`)
3. Di repo, buka **Settings → Secrets and variables → Actions → New repository secret**, lalu buat dua secret:
   * `GOOGLE_SERVICES_MOBILE` = base64 dari file milik `com.tvkontrol.mobile`
   * `GOOGLE_SERVICES_TV` = base64 dari file milik `com.tvkontrol.tv`
4. Buka tab **Actions → Build APK → Run workflow**. Build juga berjalan otomatis setiap ada push ke `main`.
5. Setelah selesai (±5–10 menit), buka run tersebut, lalu unduh **tvkontrol-mobile** dan **tvkontrol-tv** di bagian *Artifacts*. Keduanya berupa file zip yang berisi APK.

### 3. Pasang di Google TV
1. Di TV: *Settings → System → About* → klik **Android TV OS build** 7× untuk mengaktifkan Developer options.
2. *Settings → System → Developer options* → aktifkan **USB debugging** / **Wireless debugging**.
3. Dari komputer (satu WiFi dengan TV):
   ```bash
   adb connect <IP-TV>:5555          # di Google TV 12+ mungkin perlu pairing: adb pair <IP>:<port>
   adb install tv/build/outputs/apk/debug/tv-debug.apk

   # izin admin (agar bisa mematikan layar)
   adb shell dpm set-active-admin com.tvkontrol.tv/.AdminReceiver
   # izin layar kunci di atas aplikasi lain
   adb shell appops set com.tvkontrol.tv SYSTEM_ALERT_WINDOW allow
   ```
   Kedua izin ini juga bisa diaktifkan dari tombol **Aktifkan** di aplikasi TV, jika TV Anda menyediakan menunya.
4. Buka aplikasi **TV Kontrol** di TV sekali saja. Setelah itu service berjalan otomatis, termasuk setelah TV restart.

### 4. Pasang di HP
Instal `mobile-debug.apk`, buka aplikasinya, lalu ketik 6 angka yang tampil di TV. Selesai.
Untuk menghubungkan HP lain (misalnya HP pasangan), tekan **Buat kode baru** di TV.

---

## Struktur data Firebase

```
pairCodes/{6digit}      { deviceId, expiresAt }                        ← dibuat TV, berlaku 10 menit
devices/{deviceId}/
    tvUid               uid anonim milik TV
    owners/{uid}        kode pairing yang dipakai (diverifikasi rules)
    settings/           manualOff, offReason, dailyLimitMin, extraMin, extraDate, sleepTimerEndAt   ← ditulis HP
    command/wakeAt      timestamp server, memicu TV untuk bangun
    state/              online, screenOn, blocked, blockReason, usedTodayMin, date, hasAdmin, hasOverlay, lastSeen  ← ditulis TV
```

Rules memastikan hanya TV itu sendiri dan HP yang sudah dipasangkan yang bisa membaca atau mengubah data TV.

## File penting

| File | Isi |
|------|-----|
| `mobile/.../ui/Screens.kt` | Seluruh UI HP (pairing + layar kontrol) |
| `mobile/.../MainViewModel.kt` | Logika tombol |
| `mobile/.../Repo.kt` | Akses Firebase dari HP |
| `tv/.../ControlService.kt` | Otak di TV: dengar perintah, hitung waktu, kunci/tidurkan/bangunkan |
| `tv/.../BlockOverlay.kt` | Layar kunci hitam |
| `tv/.../TvMainActivity.kt` | Layar setup di TV (kode pairing, izin) |
| `firebase/database.rules.json` | Aturan keamanan database |
