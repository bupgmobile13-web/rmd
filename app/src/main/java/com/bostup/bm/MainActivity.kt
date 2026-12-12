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

    private val prefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshStatus() }
    private val askNotif =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startBoost() else switchPower.isChecked = false
        }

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

        switchPower.setOnClickListener {
            if (switchPower.isChecked) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                else startBoost()
            } else stopService(Intent(this, BoostService::class.java))
        }

        seekVolume.max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        seekVolume.onChange { value, fromUser ->
            if (fromUser) audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
            tvVolume.text = "Volume perangkat: ${value * 100 / seekVolume.max}%"
        }

        seekBoost.max = 20
        seekBoost.progress = prefs.getInt(BoostService.KEY_DB, 0).coerceIn(0, 20)
        updateBoostLabel(seekBoost.progress)
        seekBoost.onChange { value, fromUser ->
            updateBoostLabel(value)
            if (fromUser) {
                prefs.edit().putInt(BoostService.KEY_DB, value).apply()
                if (switchPower.isChecked) startBoost()
            }
        }
        refreshStatus()
        syncVolume()
    }

    override fun onStart() {
        super.onStart()
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        refreshStatus()
    }

    override fun onStop() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onStop()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            seekVolume.postDelayed({ syncVolume() }, 120)
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun updateBoostLabel(value: Int) {
        tvBoost.text = "Gain efek per aplikasi: +$value dB"
    }

    private fun startBoost() {
        val intent = Intent(this, BoostService::class.java)
            .putExtra(BoostService.EXTRA_DB, seekBoost.progress)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun refreshStatus() {
        if (!::tvStatus.isInitialized) return
        tvStatus.text = prefs.getString(BoostService.KEY_STATUS, "Nonaktif")
        if (::switchPower.isInitialized) {
            switchPower.isChecked = prefs.getBoolean(BoostService.KEY_RUNNING, false)
        }
    }

    private fun syncVolume() {
        seekVolume.progress = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun SeekBar.onChange(block: (Int, Boolean) -> Unit) {
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) = block(progress, fromUser)
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }
}
