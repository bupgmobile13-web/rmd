# Rahmad — Global Output-Mix Probe (Phase 1)

Paket aplikasi: `com.bostup.bm`  
Target pengujian: Samsung M31 / Android 12.

## Apa yang diubah

Versi ini sengaja menghapus jalur efek per-sesi, deteksi sesi tersembunyi, dan pemutar internal. Aplikasi hanya mencoba membuat `LoudnessEnhancer` pada audio session `0` (output mix), sehingga pengujian tidak lagi mencampur klaim dari beberapa jalur yang berbeda.

Status aplikasi membedakan:
- **Objek efek berhasil dibuat**: Android mengizinkan pembuatan objek efek session 0.
- **Cakupan semua aplikasi**: tetap belum terbukti sampai diuji pada jalur output nyata. API aplikasi biasa tidak memberi hak untuk mengambil alih seluruh output Android.

## Batas teknis penting

Ini BELUM mengganti jalur pemutaran sistem dan tidak dapat menjamin seluruh aplikasi diproses. Android 12 menggunakan Audio HAL HIDL 7.0; implementasi penuh memerlukan integrasi pada build platform/vendor yang cocok dengan perangkat, termasuk konfigurasi audio policy/effects dan implementasi HAL. APK biasa tidak dapat mengganti AudioFlinger atau vendor Audio HAL.

Referensi arsitektur resmi:
- https://source.android.com/docs/core/audio/hidl-implement
- https://source.android.com/docs/core/audio/implement

## Build

GitHub Actions: push ke `main`/`master`, lalu unduh artefak `Rahmad-debug-apk` dari tab Actions.

Android Studio: buka folder proyek dan jalankan `assembleDebug`.
