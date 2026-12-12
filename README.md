# Rahmad

Dasar aplikasi Android untuk menguatkan (boost) suara.
Paket: `com.bostup.bm`

Hak cipta (c) Banjarmadu

## Fitur
- Slider **Volume**: mengatur volume musik perangkat (level asli HP).
- Slider **Booster**: gain digital tambahan 0 sampai +20 dB (LoudnessEnhancer).
- Foreground service dengan notifikasi agar tetap berjalan di latar belakang.
- Boost untuk audio aplikasi lain lewat dua jalur: efek global (sesi 0) dan sesi
  pemutar yang menyiarkan ID sesinya.

## Batasan
- Boost semua aplikasi tidak dijamin di semua HP. Efek global hanya didukung di
  sebagian perangkat/ROM, dan sebagian aplikasi (mis. browser) tidak menyiarkan sesi audionya.
- Di layar utama ada status: apakah efek global aktif dan berapa sesi aplikasi terdeteksi.
- Boost di atas sekitar +10 dB bisa membuat suara pecah dan berisiko untuk speaker.
- Beberapa HP (Xiaomi, Oppo, Vivo, Realme) mematikan service di latar belakang;
  atur baterai aplikasi ke "Tanpa batasan".

## Build
**Lewat GitHub Actions:** push ke branch `main`, buka tab *Actions*, lalu unduh artefak
`Rahmad-debug-apk`.

**Lewat Android Studio:** buka folder proyek ini, tunggu Gradle sync, lalu Run.

## Struktur
- `app/` : proyek utama (Kotlin).
- `alternatif-java/` : versi Java dari `MainActivity` dan `BoostService`
  (ganti file Kotlin dengan versi ini jika ingin memakai Java).

## Rencana berikutnya
- Tombol berhenti di notifikasi
- Pengecekan status service yang sebenarnya
- Dialog pengaturan optimasi baterai
- Mulai otomatis setelah restart
