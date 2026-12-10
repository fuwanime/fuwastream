# Audit SDK & Dependency Pihak Ketiga

Audit ini mencatat setiap dependency runtime aplikasi, tujuannya, dan apakah ia mengumpulkan
atau mengirim data pengguna. Sumber: `gradle/libs.versions.toml` + `app/build.gradle.kts`.

## Ringkasan

- **Tidak ada** SDK analitik (Firebase Analytics, Google Analytics, Mixpanel, Amplitude, dll).
- **Tidak ada** SDK iklan (AdMob, AppLovin, Unity Ads, dll).
- **Tidak ada** SDK crash reporting (Crashlytics, Sentry, Bugsnag, dll).
- **Tidak ada** SDK identitas/sosial (Google Sign-In, Facebook SDK, dll).
- Semua dependency berlisensi open source (Apache-2.0 / MIT / BSD).

## Dependency runtime

| Dependency | Versi | Fungsi | Data keluar |
| --- | --- | --- | --- |
| AndroidX Core KTX | 1.18.0 | Fondasi Android | — |
| Lifecycle (runtime, compose, viewmodel) | 2.9.2 | Siklus hidup & ViewModel | — |
| Activity Compose | 1.10.1 | Activity + Compose | — |
| Compose BOM / UI / Material3 | 2025.07.00 | Antarmuka | — |
| Material Icons Extended | (BOM) | Ikon | — |
| Navigation Compose | 2.9.3 | Navigasi layar | — |
| Room (runtime, ktx, compiler) | 2.7.2 | Database lokal (favorit, riwayat, unduhan) | — (lokal) |
| DataStore Preferences | 1.1.7 | Penyimpanan pengaturan & sesi usia | — (lokal) |
| Kotlin Coroutines | 1.10.2 | Konkurensi | — |
| Coil 3 (Compose + network-okhttp) | 3.4.0 | Pemuatan gambar poster/thumbnail | Mengambil gambar dari API pihak ketiga (IP, UA) |
| Retrofit + converter-moshi | 2.12.0 | Klien HTTP katalog | Permintaan ke API pihak ketiga |
| OkHttp (+ logging interceptor) | 4.12.0 | Transport HTTP | Header permintaan (UA) |
| Moshi | 1.15.2 | Parsing JSON | — |
| Media3 ExoPlayer (+ HLS, OkHttp datasource, UI) | 1.8.0 | Pemutaran video | Streaming langsung dari sumber video pihak ketiga |
| CameraX | 1.4.2 | Pemindai QR untuk transfer antarperangkat (izin CAMERA) | — (frame kamera diproses lokal) |
| ZXing core | 3.5.3 | Membuat dan membaca kode QR | — |
| Glance, Haze, material-kolor, Palette, ProfileInstaller | (lihat libs.versions.toml) | Widget, efek blur, warna dinamis, baseline profile | — |
| WorkManager | 2.10.0 | Pemeriksaan episode baru (6 jam) | Permintaan ke API pihak ketiga |
| JUnit | 4.13.2 | Unit test (test-only) | — |

## Permukaan jaringan

Daftar domain lengkap ada di `ThirdPartyHosts.kt` dan `docs/legal/privacy.md`; `ThirdPartyHostsTest`
menggagalkan build jika kode menyebut domain yang tidak ada di tabel itu.

| Tujuan | Dipanggil oleh | Data |
| --- | --- | --- |
| `animein.net`, `kuramanime.ing`, `animekompi.sbs`, `rajadonghua.com`, `pixeldrain.com`, `blogger.com`, `otakudesu.blog`, `desustream.net`, `desustream.com`, `odcloud.net`, `odvidhide.com`, `archive.org` | Retrofit / OkHttp / WorkManager / DownloadManager (katalog, tautan stream, unduhan) | IP, User-Agent, permintaan katalog/stream |
| `shinigami.io`, `komiku.org`, `rawkuma.net`, `webtoons.com`, `katamanga.com`, `kakamanga.com`, `natomanga.com`, `nelomanga.com`, `mangapark.cc`, `ranahnovel.com` | OkHttp / Retrofit (katalog manga dan novel) | IP, User-Agent, permintaan katalog |
| `pstatic.net`, `rawkuma.com`, dan CDN gambar dinamis | OkHttp / Coil / pengunduh halaman | IP, User-Agent, permintaan gambar |
| `anilist.co`, `aniskip.com` | Retrofit (metadata, lewati intro) | IP, judul yang dicari |
| `dns.google` | DNS-over-HTTPS untuk beberapa host manga | Nama host manga yang dicari |
| `mangatranslate.com` + URL penyimpanan dinamis | OkHttp (terjemahan cloud) | **Gambar halaman manga**, email/kata sandi/kunci API akun otomatis |
| `akunlama.com` | OkHttp (kotak masuk email sekali pakai untuk akun otomatis) | Nama kotak masuk, isi email verifikasi |
| Proxy HTTP publik (daftar IP:port di kode) | OkHttp (pembuatan akun dan panggilan MangaTranslate) | IP, host tujuan, waktu (bukan isi HTTPS) |
| `github.com`, `api.github.com`, `githubusercontent.com` | UpdateRepository, AppInstaller | IP, User-Agent, path repositori |
| `youtube.com`, `youtube-nocookie.com`, `google.com`, `gstatic.com`, `googlevideo.com`, `ytimg.com`, `dailymotion.com`, `dmcdn.net`, `youtu.be` | Pemutar trailer (WebView dan resolver stream) | IP, User-Agent, cookie/local storage WebView |
| Host video pihak ketiga | ExoPlayer / DownloadManager | IP, User-Agent, permintaan byte-range |

Tidak ada endpoint milik pengembang. Tidak ada telemetri. `usesCleartextTraffic` aktif (hop proxy HTTP
dan Referer Webtoon).

## Temuan

1. **OkHttp logging interceptor** terpasang hanya untuk build debug; tidak aktif di rilis.
2. **DownloadManager** mengunduh langsung dari host video pihak ketiga; file disimpan di
   penyimpanan privat aplikasi (`getExternalFilesDir(Movies)`).
3. **Coil** menyimpan cache gambar di `cacheDir/image_cache` (maks 256 MB) — dapat dihapus lewat
   Pengaturan sistem atau "Hapus semua data".
4. **Terjemahan manga** berjalan di cloud (MangaTranslate), bukan di perangkat; tidak ada dependency
   ML Kit. Akun, email sekali pakai, dan proxy publik dijelaskan di kebijakan privasi.
5. CameraX hanya meminta izin CAMERA untuk pemindai QR transfer data. Tidak ada dependency yang meminta
   akses ke kontak, lokasi, mikrofon, atau penyimpanan eksternal publik.
6. "Hapus semua data" juga menghapus file akun penerjemah, semua cache, data WebView, dan melepas izin
   folder; berkas cadangan di folder pilihan pengguna tidak disentuh.
