// Copyright (c) Banjarmadu
package com.bostup.bm

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var audioManager: AudioManager
    private lateinit var prefs: SharedPreferences
    private lateinit var switchPower: SwitchCompat
    private lateinit var seekVolume: SeekBar
    private lateinit var seekBoost: SeekBar
    private lateinit var tvVolume: TextView
    private lateinit var tvBoost: TextView
    private lateinit var tvStatus: TextView

    // Dipegang sebagai field agar tidak dibersihkan garbage collector
    private val prefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshStatus() }

    private val askNotif =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { startBoost() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        volumeControlStream = AudioManager.STREAM_MUSIC
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        prefs = getSharedPreferences(BoostService.PREFS, MODE_PRIVATE)

        switchPower = findViewById(R.id.switchPower)
        seekVolume = findViewById(R.id.seekVolume)
        seekBoost = findViewById(R.id.seekBoost)
        tvVolume = findViewById(R.id.tvVolume)
        tvBoost = findViewById(R.id.tvBoost)
        tvStatus = findViewById(R.id.tvStatus)

        // Switch on/off (pakai click agar perubahan programatik tidak memicu aksi)
        switchPower.setOnClickListener {
            if (switchPower.isChecked) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    startBoost()
                }
            } else {
                stopService(Intent(this, BoostService::class.java))
            }
        }

        // SLIDER 1: volume asli perangkat (stream musik)
        seekVolume.max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        seekVolume.onChange { progress, fromUser ->
            if (fromUser) audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
            tvVolume.text = "Volume: ${progress * 100 / seekVolume.max}%"
        }

        // SLIDER 2: booster (gain digital tambahan, 0 sampai 20 dB)
        seekBoost.progress = prefs.getInt(BoostService.KEY_DB, 0)
        tvBoost.text = "Booster: +${seekBoost.progress} dB"
        seekBoost.onChange { progress, fromUser ->
            tvBoost.text = "Booster: +$progress dB"
            if (fromUser) {
                prefs.edit().putInt(BoostService.KEY_DB, progress).apply()
                if (switchPower.isChecked) startBoost() // kirim nilai baru ke service
            }
        }
    }

    override fun onStart() {
        super.onStart()
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        refreshStatus()
        syncVolume()
    }

    override fun onStop() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onStop()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            seekVolume.postDelayed({ syncVolume() }, 100)
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun startBoost() {
        val i = Intent(this, BoostService::class.java)
            .putExtra(BoostService.EXTRA_DB, seekBoost.progress)
        ContextCompat.startForegroundService(this, i)
    }

    private fun refreshStatus() {
        tvStatus.text = prefs.getString(BoostService.KEY_STATUS, "Nonaktif")
        switchPower.isChecked = prefs.getBoolean(BoostService.KEY_RUNNING, false)
    }

    private fun syncVolume() {
        seekVolume.progress = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun SeekBar.onChange(block: (progress: Int, fromUser: Boolean) -> Unit) {
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                block(progress, fromUser)
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
    }
}
