package com.gyroaim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.Toast;

public class GyroControlReceiver extends BroadcastReceiver {

    public static final String ACTION_TOGGLE = "com.gyroaim.ACTION_TOGGLE";
    public static final String ACTION_STOP = "com.gyroaim.ACTION_STOP";
    public static final String ACTION_FLIP_X = "com.gyroaim.ACTION_FLIP_X";
    public static final String ACTION_FLIP_Y = "com.gyroaim.ACTION_FLIP_Y";
    public static final String ACTION_CALIB = "com.gyroaim.ACTION_CALIB";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        SharedPreferences prefs = context.getSharedPreferences("gyroaim", Context.MODE_PRIVATE);
        if (ACTION_TOGGLE.equals(action)) {
            GyroAimService.toggle();
            if (GyroAimService.isEnabled() && !GyroAimService.isConnected()) {
                Toast.makeText(context, "Сначала включи Gyro Aim в Спец. возможностях", Toast.LENGTH_LONG).show();
            } else if (OverlayService.isRunning()) {
                OverlayService.refreshUi();
            } else {
                Intent svc = new Intent(context, OverlayService.class);
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    context.startForegroundService(svc);
                } else {
                    context.startService(svc);
                }
            }
        } else if (ACTION_STOP.equals(action)) {
            context.stopService(new Intent(context, OverlayService.class));
            GyroAimService.setEnabled(false);
        } else if (ACTION_FLIP_X.equals(action)) {
            boolean v = !prefs.getBoolean("invert_x", false);
            prefs.edit().putBoolean("invert_x", v).apply();
            OverlayService.refreshUi();
            Toast.makeText(context, v ? "Горизонталь: инвертирована ⇄" : "Горизонталь: обычная ⇄",
                    Toast.LENGTH_SHORT).show();
        } else if (ACTION_FLIP_Y.equals(action)) {
            boolean v = !prefs.getBoolean("invert_y", true);
            prefs.edit().putBoolean("invert_y", v).apply();
            OverlayService.refreshUi();
            Toast.makeText(context, v ? "Вертикаль: инвертирована ⇅" : "Вертикаль: обычная ⇅",
                    Toast.LENGTH_SHORT).show();
        } else if (ACTION_CALIB.equals(action)) {
            if (OverlayService.isRunning()) {
                OverlayService.requestCalibration();
            } else {
                Toast.makeText(context, "Сначала запусти плавающую кнопку", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
