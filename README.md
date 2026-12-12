# BoostUp — eksperimen global output mix

Versi ini mencoba memasang efek pada **audio session 0 (global output mix)**:
- `DynamicsProcessing(0, 0, config)` untuk jalur pemrosesan output global (Android API 28+).
- `LoudnessEnhancer(0)` untuk gain global yang diatur dari slider.
- `AudioPlaybackCallback` hanya memantau jumlah playback aktif; callback tidak mengambil isi audio.
- Tidak memakai `AudioRecord`, tidak menangkap lalu memutar ulang audio, dan tidak membuat jalur duplikasi sendiri.

## Batas penting
Pemasangan efek pada session 0 tidak dijamin oleh Android. Keberhasilan bergantung pada versi Android, implementasi vendor, dan kebijakan audio effect perangkat. Status aplikasi membedakan efek yang berhasil dibuat dari yang gagal. Callback playback hanya bukti aktivitas pemutaran, bukan bukti bahwa efek global benar-benar terdengar pada semua aplikasi.

`DynamicsProcessing` memerlukan Android API 28 atau lebih baru. Pada API 26–27, hanya percobaan `LoudnessEnhancer(0)` yang dilakukan.

Mulai dari gain rendah. Gain positif dapat menyebabkan clipping pada materi audio tertentu.

## Build
GitHub Actions menjalankan `gradle assembleDebug` dan mengunggah APK debug sebagai artifact.
