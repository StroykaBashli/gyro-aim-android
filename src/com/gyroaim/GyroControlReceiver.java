package com.gyroaim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

public class GyroControlReceiver extends BroadcastReceiver {

    public static final String ACTION_TOGGLE = "com.gyroaim.ACTION_TOGGLE";
    public static final String ACTION_STOP = "com.gyroaim.ACTION_STOP";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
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
        }
    }
}
