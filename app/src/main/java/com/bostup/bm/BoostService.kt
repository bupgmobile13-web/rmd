// Copyright (c) Banjarmadu
package com.bostup.bm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class BoostService : Service() {

    companion object {
        const val EXTRA_DB = "db"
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
    private val sessions = HashMap<Int, LoudnessEnhancer>()
    private var receiverRegistered = false

    // Pemutar yang mendukung standar efek audio akan menyiarkan ID sesi mereka
    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> attach(id)
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> detach(id)
            }
            publishStatus(true)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        boostDb = if (intent?.hasExtra(EXTRA_DB) == true) {
            intent.getIntExtra(EXTRA_DB, 0)
        } else {
            prefs.getInt(KEY_DB, 0)
        }
        prefs.edit().putInt(KEY_DB, boostDb).apply()

        startInForeground()
        if (globalEnhancer == null) attachGlobal()
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            }
            ContextCompat.registerReceiver(
                this, sessionReceiver, filter, ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        }
        applyGain()
        publishStatus(true)
        return START_STICKY
    }

    private fun attachGlobal() {
        // Sesi 0 = efek global. Hanya berfungsi di sebagian perangkat/versi Android.
        globalEnhancer = try {
            LoudnessEnhancer(0).apply { setEnabled(true) }
        } catch (e: Exception) {
            Log.w(TAG, "Efek global tidak didukung: ${e.message}")
            null
        }
    }

    private fun attach(id: Int) {
        if (id <= 0 || sessions.containsKey(id)) return
        try {
            sessions[id] = LoudnessEnhancer(id).apply {
                setTargetGain(boostDb * 100)
                setEnabled(true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gagal pasang efek di sesi $id: ${e.message}")
        }
    }

    private fun detach(id: Int) {
        sessions.remove(id)?.release()
    }

    private fun applyGain() {
        val mb = boostDb * 100 // 1 dB = 100 milibel
        try { globalEnhancer?.setTargetGain(mb) } catch (_: Exception) {}
        sessions.values.forEach {
            try { it.setTargetGain(mb) } catch (_: Exception) {}
        }
    }

    private fun publishStatus(running: Boolean) {
        val g = if (globalEnhancer != null) "aktif" else "tidak didukung"
        val text = if (running) {
            "Global: $g\nSesi aplikasi terdeteksi: ${sessions.size}"
        } else {
            "Nonaktif"
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_STATUS, text)
            .putBoolean(KEY_RUNNING, running)
            .apply()
    }

    private fun startInForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Booster suara", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Booster suara aktif")
            .setContentText("+$boostDb dB")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            unregisterReceiver(sessionReceiver)
            receiverRegistered = false
        }
        globalEnhancer?.release()
        globalEnhancer = null
        sessions.values.forEach { it.release() }
        sessions.clear()
        publishStatus(false)
        super.onDestroy()
    }
}
