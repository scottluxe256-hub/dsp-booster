package com.ishaq.audiobooster;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;

public class MainActivity extends Activity {

    private Button btnToggle;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        btnToggle = findViewById(R.id.btnToggle);
        tvStatus = findViewById(R.id.tvStatus);

        // Minta izin notifikasi di Android 13+ agar ForegroundService aman di latar belakang
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
            }
        }

        updateUI(AudioBoosterService.isRunning);

        btnToggle.setOnClickListener(v -> {
            Intent serviceIntent = new Intent(this, AudioBoosterService.class);
            if (!AudioBoosterService.isRunning) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent);
                } else {
                    startService(serviceIntent);
                }
                updateUI(true);
            } else {
                stopService(serviceIntent);
                updateUI(false);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateUI(AudioBoosterService.isRunning);
    }

    private void updateUI(boolean active) {
        if (active) {
            tvStatus.setText("Status: ON [" + AudioBoosterService.activeEngine + "]");
            tvStatus.setTextColor(Color.parseColor("#FF4500"));
            btnToggle.setText("MATIKAN (OFF)");
            btnToggle.setBackgroundColor(Color.parseColor("#FF4500"));
        } else {
            tvStatus.setText("Status: OFF (Mode Normal)");
            tvStatus.setTextColor(Color.parseColor("#888888"));
            btnToggle.setText("NYALAKAN (ON)");
            btnToggle.setBackgroundColor(Color.parseColor("#1E1E1E"));
        }
    }
}
