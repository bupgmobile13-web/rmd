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
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Eksperimen efek per sesi aplikasi.
 * Tidak memasang efek global pada session 0 dan tidak memutar ulang audio.
 * Sesi didapat dari broadcast kontrol efek audio atau, bila diizinkan OS,
 * dari AudioPlaybackConfiguration melalui API refleksi (jalur eksperimental).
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
        private const val MAX_SESSIONS = 48
        private const val TAG = "BoostService"
    }

    private var boostDb = 0
    private val effects = HashMap<Int, LoudnessEnhancer>()
    private val broadcastSessions = HashSet<Int>()
    private val detectedSessions = HashSet<Int>()
    private var receiverRegistered = false
    private var callbackRegistered = false
    private var callbackSeen = false
    private var callbackSessionRead = false

    private val handler = Handler(Looper.getMainLooper())
    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    if (attach(id)) broadcastSessions.add(id)
                }
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    broadcastSessions.remove(id)
                    releaseIfUnreferenced(id)
                }
            }
            publishStatus(true)
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            callbackSeen = true
            val nowActive = HashSet<Int>()
            for (config in configs) {
                val id = readSessionId(config)
                if (id > 0) {
                    callbackSessionRead = true
                    nowActive.add(id)
                    if (attach(id)) detectedSessions.add(id)
                }
            }
            val ended = detectedSessions.filter { it !in nowActive }
            ended.forEach {
                detectedSessions.remove(it)
                releaseIfUnreferenced(it)
            }
            publishStatus(true)
        }
    }

    private fun readSessionId(config: AudioPlaybackConfiguration): Int = try {
        val method = config.javaClass.getMethod("getSessionId")
        (method.invoke(config) as? Int) ?: -1
    } catch (e: Throwable) {
        Log.d(TAG, "Session ID tidak dapat dibaca: ${e.javaClass.simpleName}")
        -1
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
        registerListeners()
        effects.values.forEach { effect ->
            try { effect.setTargetGain(boostDb * 100) } catch (_: Exception) {}
        }
        publishStatus(true)
        return START_STICKY
    }

    private fun registerListeners() {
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
        if (!callbackRegistered) {
            try {
                audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
                callbackRegistered = true
            } catch (e: Exception) {
                Log.w(TAG, "Callback pemutaran tidak tersedia: ${e.message}")
            }
        }
    }

    private fun attach(id: Int): Boolean {
        if (id <= 0) return false
        if (effects.containsKey(id)) return true
        if (effects.size >= MAX_SESSIONS) {
            Log.w(TAG, "Batas sesi tercapai; sesi baru dilewati")
            return false
        }
        return try {
            val effect = LoudnessEnhancer(id)
            effect.setTargetGain(boostDb * 100)
            effect.enabled = true
            effects[id] = effect
            Log.i(TAG, "LoudnessEnhancer terpasang pada session=$id")
            true
        } catch (e: Throwable) {
            Log.w(TAG, "Gagal memasang efek pada session=$id: ${e.message}")
            false
        }
    }

    private fun releaseIfUnreferenced(id: Int) {
        if (id <= 0 || id in broadcastSessions || id in detectedSessions) return
        effects.remove(id)?.let {
            try { it.release() } catch (_: Exception) {}
        }
    }

    private fun publishStatus(running: Boolean) {
        val callbackText = when {
            callbackSessionRead -> "bisa membaca ID sesi"
            callbackSeen -> "callback aktif, tetapi ID sesi dibatasi sistem"
            else -> "menunggu aktivitas audio"
        }
        val status = if (!running) "Nonaktif" else
            "Mode: efek per sesi aplikasi\n" +
            "Efek terpasang: ${effects.size} sesi\n" +
            "Broadcast pemutar: ${broadcastSessions.size} sesi\n" +
            "Deteksi playback: ${detectedSessions.size} sesi\n" +
            "Akses otomatis: $callbackText\n" +
            "Gain: +$boostDb dB"
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_STATUS, status)
            .putBoolean(KEY_RUNNING, running)
            .apply()
    }

    private fun startInForeground() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Efek audio per aplikasi", NotificationManager.IMPORTANCE_LOW)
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
            .setContentTitle("Efek audio per aplikasi aktif")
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
        if (receiverRegistered) {
            try { unregisterReceiver(sessionReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        if (callbackRegistered) {
            try { audioManager.unregisterAudioPlaybackCallback(playbackCallback) } catch (_: Exception) {}
            callbackRegistered = false
        }
        effects.values.forEach { try { it.release() } catch (_: Exception) {} }
        effects.clear()
        broadcastSessions.clear()
        detectedSessions.clear()
        publishStatus(false)
        super.onDestroy()
    }
}
