// Copyright (c) Banjarmadu
package com.bostup.bm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.util.HashMap;
import java.util.Map;

public class BoostService extends Service {

    public static final String EXTRA_DB = "db";
    public static final String PREFS = "boost_prefs";
    public static final String KEY_DB = "boost_db";
    public static final String KEY_STATUS = "status";
    public static final String KEY_RUNNING = "running";
    private static final String CHANNEL_ID = "boost_channel";
    private static final int NOTIF_ID = 1;
    private static final String TAG = "BoostService";

    private int boostDb = 0;
    private LoudnessEnhancer globalEnhancer;
    private final Map<Integer, LoudnessEnhancer> sessions = new HashMap<>();
    private boolean receiverRegistered = false;

    // Pemutar yang mendukung standar efek audio akan menyiarkan ID sesi mereka
    private final BroadcastReceiver sessionReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1);
            String action = intent.getAction();
            if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(action)) {
                attach(id);
            } else if (AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION.equals(action)) {
                detach(id);
            }
            publishStatus(true);
        }
    };

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (intent != null && intent.hasExtra(EXTRA_DB)) {
            boostDb = intent.getIntExtra(EXTRA_DB, 0);
        } else {
            boostDb = prefs.getInt(KEY_DB, 0);
        }
        prefs.edit().putInt(KEY_DB, boostDb).apply();

        startInForeground();
        if (globalEnhancer == null) attachGlobal();
        if (!receiverRegistered) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
            filter.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
            ContextCompat.registerReceiver(this, sessionReceiver, filter,
                    ContextCompat.RECEIVER_EXPORTED);
            receiverRegistered = true;
        }
        applyGain();
        publishStatus(true);
        return START_STICKY;
    }

    private void attachGlobal() {
        // Sesi 0 = efek global. Hanya berfungsi di sebagian perangkat/versi Android.
        try {
            globalEnhancer = new LoudnessEnhancer(0);
            globalEnhancer.setEnabled(true);
        } catch (Exception e) {
            Log.w(TAG, "Efek global tidak didukung: " + e.getMessage());
            globalEnhancer = null;
        }
    }

    private void attach(int id) {
        if (id <= 0 || sessions.containsKey(id)) return;
        try {
            LoudnessEnhancer le = new LoudnessEnhancer(id);
            le.setTargetGain(boostDb * 100);
            le.setEnabled(true);
            sessions.put(id, le);
        } catch (Exception e) {
            Log.w(TAG, "Gagal pasang efek di sesi " + id + ": " + e.getMessage());
        }
    }

    private void detach(int id) {
        LoudnessEnhancer le = sessions.remove(id);
        if (le != null) le.release();
    }

    private void applyGain() {
        int mb = boostDb * 100; // 1 dB = 100 milibel
        try {
            if (globalEnhancer != null) globalEnhancer.setTargetGain(mb);
        } catch (Exception ignored) {}
        for (LoudnessEnhancer le : sessions.values()) {
            try {
                le.setTargetGain(mb);
            } catch (Exception ignored) {}
        }
    }

    private void publishStatus(boolean running) {
        String g = globalEnhancer != null ? "aktif" : "tidak didukung";
        String text = running
                ? "Global: " + g + "\nSesi aplikasi terdeteksi: " + sessions.size()
                : "Nonaktif";
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_STATUS, text)
                .putBoolean(KEY_RUNNING, running)
                .apply();
    }

    private void startInForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL_ID, "Booster suara", NotificationManager.IMPORTANCE_LOW));
        }
        PendingIntent open = PendingIntent.getActivity(
                this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Booster suara aktif")
                .setContentText("+" + boostDb + " dB")
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    @Override
    public void onDestroy() {
        if (receiverRegistered) {
            unregisterReceiver(sessionReceiver);
            receiverRegistered = false;
        }
        if (globalEnhancer != null) {
            globalEnhancer.release();
            globalEnhancer = null;
        }
        for (LoudnessEnhancer le : sessions.values()) le.release();
        sessions.clear();
        publishStatus(false);
        super.onDestroy();
    }
}
