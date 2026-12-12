// Copyright (c) Banjarmadu
package com.bostup.bm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat

/**
 * Eksperimen pemrosesan OUTPUT MIX global pada audio session 0.
 * Tidak mengambil atau memutar ulang audio. AudioPlaybackCallback hanya
 * dipakai untuk memantau aktivitas playback, bukan mengambil isi audio.
 */
class BoostService : Service() {
    companion object {
        const val EXTRA_DB = "db"
        const val ACTION_QUIT = "com.bostup.bm.QUIT"
        const val PREFS = "boost_prefs"
        const val KEY_DB = "boost_db"
        const val KEY_STATUS = "status"
        const val KEY_RUNNING = "running"
        private const val CHANNEL_ID = "boost_channel"
        private const val NOTIF_ID = 1
        private const val TAG = "BoostService"
    }

    private var boostDb = 0
    private var dynamics: DynamicsProcessing? = null
    private var enhancer: LoudnessEnhancer? = null
    private var callbackRegistered = false
    private var playbackCount = 0
    private val handler = Handler(Looper.getMainLooper())
    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            playbackCount = configs.count { it.playerState == AudioPlaybackConfiguration.PLAYER_STATE_STARTED }
            publishStatus(true)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_QUIT) {
            stopSelf()
            return START_NOT_STICKY
        }

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        boostDb = if (intent?.hasExtra(EXTRA_DB) == true) {
            intent.getIntExtra(EXTRA_DB, 0)
        } else prefs.getInt(KEY_DB, 0)
        boostDb = boostDb.coerceIn(0, 20)
        prefs.edit().putInt(KEY_DB, boostDb).apply()

        startInForeground()
        setupEffects()
        registerPlaybackMonitor()
        publishStatus(true)
        return START_STICKY
    }

    /**
     * Memasang efek pada session 0 (global output mix).
     * Ketersediaan dan izin pemasangan bergantung pada implementasi Android/OEM.
     */
    private fun setupEffects() {
        if (Build.VERSION.SDK_INT >= 28 && dynamics == null) {
            try {
                val config = DynamicsProcessing.Config.Builder(
                    2,   // channel count stereo
                    true,  // pre-EQ
                    false, // multiband compressor
                    true,  // post-EQ
                    true   // limiter
                ).build()
                dynamics = DynamicsProcessing(0, 0, config).also { it.enabled = true }
                Log.i(TAG, "DynamicsProcessing terpasang pada global output session 0")
            } catch (e: Throwable) {
                Log.w(TAG, "DynamicsProcessing session 0 gagal: ${e.message}")
            }
        }

        if (enhancer == null) {
            try {
                enhancer = LoudnessEnhancer(0).also {
                    it.setTargetGain(boostDb * 100)
                    it.enabled = true
                }
                Log.i(TAG, "LoudnessEnhancer terpasang pada global output session 0")
            } catch (e: Throwable) {
                Log.w(TAG, "LoudnessEnhancer session 0 gagal: ${e.message}")
            }
        } else {
            try { enhancer?.setTargetGain(boostDb * 100) } catch (_: Exception) {}
        }
    }

    private fun registerPlaybackMonitor() {
        if (callbackRegistered) return
        try {
            audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
            callbackRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Playback callback tidak tersedia: ${e.message}")
        }
    }

    private fun publishStatus(running: Boolean) {
        val dp = if (dynamics != null) "terpasang" else "gagal/tidak didukung"
        val le = if (enhancer != null) "terpasang" else "gagal"
        val monitor = if (callbackRegistered) "aktif" else "tidak tersedia"
        val status = if (!running) "Nonaktif" else
            "Mode: global output mix (session 0)\n" +
            "DynamicsProcessing: $dp\n" +
            "LoudnessEnhancer: $le\n" +
            "Monitor playback: $monitor\n" +
            "Playback aktif terdeteksi: $playbackCount\n" +
            "Gain global: +$boostDb dB"
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_STATUS, status)
            .putBoolean(KEY_RUNNING, running)
            .apply()
    }

    private fun startInForeground() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Pemrosesan audio global", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val quit = PendingIntent.getService(
            this, 1, Intent(this, BoostService::class.java).setAction(ACTION_QUIT),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Pemrosesan audio global aktif")
            .setContentText("Gain +$boostDb dB")
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Berhenti", quit)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else startForeground(NOTIF_ID, notification)
    }

    override fun onDestroy() {
        if (callbackRegistered) {
            try { audioManager.unregisterAudioPlaybackCallback(playbackCallback) } catch (_: Exception) {}
            callbackRegistered = false
        }
        try { enhancer?.release() } catch (_: Exception) {}
        try { dynamics?.release() } catch (_: Exception) {}
        enhancer = null
        dynamics = null
        playbackCount = 0
        publishStatus(false)
        super.onDestroy()
    }
}
