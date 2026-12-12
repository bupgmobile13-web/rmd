# BoostUp — eksperimen efek per aplikasi

Versi ini menguji pemasangan `LoudnessEnhancer` pada **audio session milik aplikasi pemutar**.

## Cara kerja
- Tidak memasang efek global pada session 0.
- Mendengarkan `ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` dan `ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION` dari aplikasi pemutar.
- Sebagai jalur tambahan eksperimental, memantau `AudioPlaybackCallback` dan mencoba membaca session ID dari `AudioPlaybackConfiguration`.
- Saat ID sesi tersedia, membuat `LoudnessEnhancer(sessionId)` untuk sesi tersebut.
- Tidak mengambil audio lalu memutarnya ulang, sehingga versi ini tidak membuat jalur duplikasi audio sendiri.

## Batas yang harus diuji
Android tidak menjamin semua aplikasi mengirim broadcast kontrol efek audio. Pembacaan session ID melalui refleksi juga dapat dibatasi oleh versi Android atau kebijakan non-SDK API. Karena itu, indikator aplikasi harus menunjukkan sesi yang benar-benar berhasil dipasangi efek; layanan aktif saja bukan bukti semua aplikasi terproses.

Gain dibatasi 0–20 dB. Mulai dari nilai rendah saat pengujian untuk menghindari clipping.

## Build
Workflow GitHub Actions menjalankan `gradle assembleDebug` dan mengunggah APK debug sebagai artifact.
