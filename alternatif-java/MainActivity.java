// Copyright (c) Banjarmadu
package com.bostup.bm;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

public class MainActivity extends AppCompatActivity {

    private AudioManager audioManager;
    private SharedPreferences prefs;
    private SwitchCompat switchPower;
    private SeekBar seekVolume, seekBoost;
    private TextView tvVolume, tvBoost, tvStatus;

    // Dipegang sebagai field agar tidak dibersihkan garbage collector
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener =
            (sp, key) -> refreshStatus();

    private final ActivityResultLauncher<String> askNotif =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> startBoost());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        prefs = getSharedPreferences(BoostService.PREFS, MODE_PRIVATE);

        switchPower = findViewById(R.id.switchPower);
        seekVolume = findViewById(R.id.seekVolume);
        seekBoost = findViewById(R.id.seekBoost);
        tvVolume = findViewById(R.id.tvVolume);
        tvBoost = findViewById(R.id.tvBoost);
        tvStatus = findViewById(R.id.tvStatus);

        // Switch on/off (pakai click agar perubahan programatik tidak memicu aksi)
        switchPower.setOnClickListener(v -> {
            if (switchPower.isChecked()) {
                if (Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    askNotif.launch(Manifest.permission.POST_NOTIFICATIONS);
                } else {
                    startBoost();
                }
            } else {
                stopService(new Intent(this, BoostService.class));
            }
        });

        // SLIDER 1: volume asli perangkat (stream musik)
        seekVolume.setMax(audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        seekVolume.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
                }
                tvVolume.setText("Volume: " + (progress * 100 / seekVolume.getMax()) + "%");
            }
        });

        // SLIDER 2: booster (gain digital tambahan, 0 sampai 20 dB)
        seekBoost.setProgress(prefs.getInt(BoostService.KEY_DB, 0));
        tvBoost.setText("Booster: +" + seekBoost.getProgress() + " dB");
        seekBoost.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                tvBoost.setText("Booster: +" + progress + " dB");
                if (fromUser) {
                    prefs.edit().putInt(BoostService.KEY_DB, progress).apply();
                    if (switchPower.isChecked()) startBoost(); // kirim nilai baru ke service
                }
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        prefs.registerOnSharedPreferenceChangeListener(prefsListener);
        refreshStatus();
        syncVolume();
    }

    @Override
    protected void onStop() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener);
        super.onStop();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            seekVolume.postDelayed(this::syncVolume, 100);
        }
        return super.onKeyDown(keyCode, event);
    }

    private void startBoost() {
        Intent i = new Intent(this, BoostService.class)
                .putExtra(BoostService.EXTRA_DB, seekBoost.getProgress());
        ContextCompat.startForegroundService(this, i);
    }

    private void refreshStatus() {
        tvStatus.setText(prefs.getString(BoostService.KEY_STATUS, "Nonaktif"));
        switchPower.setChecked(prefs.getBoolean(BoostService.KEY_RUNNING, false));
    }

    private void syncVolume() {
        seekVolume.setProgress(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    private abstract static class SimpleSeekListener
            implements SeekBar.OnSeekBarChangeListener {
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) {}
    }
}
