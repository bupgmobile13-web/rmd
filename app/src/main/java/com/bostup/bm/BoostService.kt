package com.bostup.bm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat

/**
 * Phase-1 global output-mix probe.
 * Session 0 requests an output-mix effect; Android/OEM policy may reject it or
 * may not apply it to every playback path. A created effect is NOT proof of
 * system-wide coverage. Full routing replacement requires a platform build
 * and vendor Audio HAL integration, not an ordinary APK.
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
    private var globalEnhancer: LoudnessEnhancer? = null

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
        ensureGlobalEffect()
        applyGain()
        publishStatus(true)
        return START_STICKY
    }

    private fun ensureGlobalEffect() {
        if (globalEnhancer != null) return
        globalEnhancer = try {
            LoudnessEnhancer(0).apply { setTargetGain(boostDb * 100); setEnabled(true) }
        } catch (e: Exception) {
            Log.e(TAG, "Session-0 output-mix effect rejected", e)
            null
        }
    }

    private fun applyGain() {
        try { globalEnhancer?.setTargetGain(boostDb * 100) }
        catch (e: Exception) { Log.w(TAG, "Could not update global gain", e) }
    }

    private fun publishStatus(running: Boolean) {
        val state = if (!running) "Nonaktif" else if (globalEnhancer != null) {
            "Objek efek output-mix (session 0): berhasil dibuat.\n" +
            "Cakupan semua aplikasi: BELUM TERBUKTI.\n" +
            "Uji dengan beberapa aplikasi dan rute headset. APK biasa tidak dapat mengganti Audio HAL."
        } else {
            "Efek output-mix session 0 ditolak/tidak didukung ROM.\n" +
            "Cakupan semua aplikasi: tidak tersedia melalui API aplikasi biasa."
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_STATUS, state).putBoolean(KEY_RUNNING, running).apply()
    }

    private fun startInForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(
            CHANNEL_ID, "Uji output audio", NotificationManager.IMPORTANCE_LOW
        ))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val quit = PendingIntent.getService(
            this, 1, Intent(this, BoostService::class.java).setAction(ACTION_QUIT),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Uji output-mix aktif")
            .setContentText("Gain +$boostDb dB")
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Berhenti", quit)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else startForeground(NOTIF_ID, notification)
    }

    override fun onDestroy() {
        try { globalEnhancer?.release() } catch (_: Exception) {}
        globalEnhancer = null
        publishStatus(false)
        super.onDestroy()
    }
}
