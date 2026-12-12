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
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaPlayer
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Mesin booster berlapis. Setiap jalur dicoba dan dilaporkan di status layar:
 *  1. Efek global (sesi 0)               : jalan di sebagian HP/ROM
 *  2. Sesi siaran pemutar                : aplikasi yang mengikuti standar efek audio
 *  3. Deteksi otomatis sesi pemutar      : eksperimental (API tersembunyi), tergantung HP
 *  4. Pemutar bawaan                     : selalu bekerja untuk file yang diputar di sini
 */
class BoostService : Service() {

    companion object {
        const val EXTRA_DB = "db"
        const val ACTION_PLAY = "com.bostup.bm.PLAY"
        const val ACTION_STOP_PLAY = "com.bostup.bm.STOP_PLAY"
        const val ACTION_QUIT = "com.bostup.bm.QUIT"
        const val PREFS = "boost_prefs"
        const val KEY_DB = "boost_db"
        const val KEY_STATUS = "status"
        const val KEY_RUNNING = "running"
        private const val CHANNEL_ID = "boost_channel"
        private const val NOTIF_ID = 1
        private const val MAX_SESSIONS = 32
        private const val TAG = "BoostService"
    }

    private var boostDb = 0
    private var globalEnhancer: LoudnessEnhancer? = null
    private val sessions = HashMap<Int, LoudnessEnhancer>()
    private val viaBroadcast = HashSet<Int>()
    private val viaAuto = HashSet<Int>()
    private val failed = HashSet<Int>()
    private var autoSupported: Boolean? = null // null = belum ada audio untuk diuji

    private var receiverRegistered = false
    private var callbackRegistered = false

    private var player: MediaPlayer? = null
    private var playerSession = -1

    private val handler = Handler(Looper.getMainLooper())
    private val am by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    // Jalur 2: pemutar menyiarkan ID sesi mereka
    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION ->
                    if (attach(id)) viaBroadcast.add(id)
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> detach(id)
            }
            publishStatus(true)
        }
    }

    // Jalur 3: pantau pemutaran aktif, lalu coba baca ID sesinya
    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            for (cfg in configs) {
                val id = sessionOf(cfg)
                if (id > 0) {
                    autoSupported = true
                    if (!sessions.containsKey(id) && attach(id)) viaAuto.add(id)
                } else if (autoSupported == null) {
                    autoSupported = false
                }
            }
            publishStatus(true)
        }
    }

    private fun sessionOf(cfg: AudioPlaybackConfiguration): Int = try {
        cfg.javaClass.getMethod("getSessionId").invoke(cfg) as Int
    } catch (e: Throwable) {
        -1
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_QUIT) {
            stopSelf()
            return START_NOT_STICKY
        }

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        boostDb = if (intent != null && intent.hasExtra(EXTRA_DB)) {
            intent.getIntExtra(EXTRA_DB, 0)
        } else {
            prefs.getInt(KEY_DB, 0)
        }
        prefs.edit().putInt(KEY_DB, boostDb).apply()

        startInForeground()
        if (globalEnhancer == null) attachGlobal()
        registerListeners()

        if (action == ACTION_STOP_PLAY) stopPlayer()
        if (action == ACTION_PLAY) intent?.data?.let { playFile(it) }

        applyGain()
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
            am.registerAudioPlaybackCallback(playbackCallback, handler)
            callbackRegistered = true
        }
    }

    // Jalur 1: efek global (sesi 0)
    private fun attachGlobal() {
        globalEnhancer = try {
            LoudnessEnhancer(0).apply { setEnabled(true) }
        } catch (e: Exception) {
            Log.w(TAG, "Efek global tidak didukung: ${e.message}")
            null
        }
    }

    // Jalur 4: pemutar bawaan (sesi audionya milik kita, jadi boost pasti terpasang)
    private fun playFile(uri: Uri) {
        stopPlayer()
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(this@BoostService, uri)
                prepare()
                setOnCompletionListener {
                    stopPlayer()
                    publishStatus(true)
                }
                start()
            }
            player = mp
            playerSession = mp.audioSessionId
            attach(playerSession)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal memutar file: ${e.message}")
            stopPlayer()
        }
    }

    private fun stopPlayer() {
        player?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        player = null
        if (playerSession > 0) detach(playerSession)
        playerSession = -1
    }

    private fun attach(id: Int): Boolean {
        if (id <= 0 || failed.contains(id)) return false
        if (sessions.containsKey(id)) return true
        if (sessions.size >= MAX_SESSIONS) trim()
        return try {
            sessions[id] = LoudnessEnhancer(id).apply {
                setTargetGain(boostDb * 100)
                setEnabled(true)
            }
            true
        } catch (e: Exception) {
            failed.add(id)
            Log.w(TAG, "Gagal pasang efek di sesi $id: ${e.message}")
            false
        }
    }

    private fun detach(id: Int) {
        sessions.remove(id)?.release()
        viaBroadcast.remove(id)
        viaAuto.remove(id)
    }

    // Jaga agar ringan: bersihkan sesi lama, sisakan pemutar bawaan
    private fun trim() {
        val iter = sessions.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.key != playerSession) {
                e.value.release()
                iter.remove()
            }
        }
        viaBroadcast.clear()
        viaAuto.clear()
    }

    private fun applyGain() {
        val mb = boostDb * 100 // 1 dB = 100 milibel
        try { globalEnhancer?.setTargetGain(mb) } catch (_: Exception) {}
        sessions.values.forEach {
            try { it.setTargetGain(mb) } catch (_: Exception) {}
        }
    }

    private fun publishStatus(running: Boolean) {
        val text = if (!running) {
            "Nonaktif"
        } else {
            val auto = when (autoSupported) {
                true -> "${viaAuto.size} sesi"
                false -> "tidak tersedia di HP ini"
                null -> "menunggu audio"
            }
            "Global: ${if (globalEnhancer != null) "aktif" else "tidak didukung"}\n" +
                "Sesi siaran pemutar: ${viaBroadcast.size}\n" +
                "Deteksi otomatis: $auto\n" +
                "Pemutar bawaan: ${if (player != null) "memutar" else "diam"}"
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_STATUS, text)
            .putBoolean(KEY_RUNNING, running)
            .apply()
    }

    private fun startInForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Booster suara", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val quit = PendingIntent.getService(
            this, 1,
            Intent(this, BoostService::class.java).setAction(ACTION_QUIT),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Booster suara aktif")
            .setContentText("+$boostDb dB")
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Berhenti", quit)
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
        if (callbackRegistered) {
            am.unregisterAudioPlaybackCallback(playbackCallback)
            callbackRegistered = false
        }
        stopPlayer()
        globalEnhancer?.release()
        globalEnhancer = null
        sessions.values.forEach { it.release() }
        sessions.clear()
        viaBroadcast.clear()
        viaAuto.clear()
        publishStatus(false)
        super.onDestroy()
    }
}
