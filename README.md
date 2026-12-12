# Rahmad

Dasar aplikasi Android untuk menguatkan (boost) suara. Paket: `com.bostup.bm`

Hak cipta (c) Banjarmadu

Tanpa root, tanpa Shizuku, tanpa library tambahan (hanya appcompat).

## Fitur
- Slider **Volume**: volume musik perangkat (level asli HP).
- Slider **Booster**: gain digital tambahan 0 sampai +20 dB (LoudnessEnhancer).
- Foreground service + notifikasi dengan tombol Berhenti.
- **Mesin booster berlapis** (status tiap jalur tampil di layar):
  1. Efek global (sesi 0): jalan di sebagian HP/ROM.
  2. Sesi siaran pemutar: aplikasi yang mengikuti standar efek audio.
  3. Deteksi otomatis sesi pemutar: eksperimental, tergantung HP.
  4. Pemutar bawaan: boost pasti bekerja untuk file yang diputar di sini.
- Buka atau **Bagikan** file audio dari aplikasi lain ke aplikasi ini, lalu langsung
  diputar dengan boost (jalur 4, dijamin bekerja).

## Batasan
- Jalur 1 sampai 3 bergantung pada HP/ROM dan aplikasinya, tidak dijamin.
  Lihat teks status di layar untuk tahu jalur mana yang aktif di HP kamu.
- Boost di atas sekitar +10 dB bisa membuat suara pecah dan berisiko untuk speaker.
- Beberapa HP (Xiaomi, Oppo, Vivo, Realme) mematikan service di latar belakang;
  atur baterai aplikasi ke "Tanpa batasan".
- Minimal Android 8.0 (SDK 26).

## Build
**GitHub Actions:** push ke `main`, buka tab *Actions*, unduh artefak `Rahmad-debug-apk`.
**Android Studio:** buka folder ini, tunggu Gradle sync, lalu Run.

## Rencana berikutnya
- Pengecekan status service yang sebenarnya
- Dialog pengaturan optimasi baterai
- Mulai otomatis setelah restart
