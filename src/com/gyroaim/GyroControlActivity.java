package com.gyroaim;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

/** Compact notification popup for in-game directionflip / calibration / pause. */
public class GyroControlActivity extends Activity {

    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_control);
        prefs = getSharedPreferences("gyroaim", MODE_PRIVATE);
        render();

        findViewById(R.id.btnFlipX).setOnClickListener(v -> {
            boolean val = !prefs.getBoolean("invert_x", false);
            prefs.edit().putBoolean("invert_x", val).apply();
            OverlayService.refreshUi();
            render();
            Toast.makeText(this, val ? "Горизонталь инвертирована" : "Горизонталь обычная", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.btnFlipY).setOnClickListener(v -> {
            boolean val = !prefs.getBoolean("invert_y", true);
            prefs.edit().putBoolean("invert_y", val).apply();
            OverlayService.refreshUi();
            render();
            Toast.makeText(this, val ? "Вертикаль инвертирована" : "Вертикаль обычная", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.btnCalibrate).setOnClickListener(v -> {
            if (!OverlayService.isRunning()) {
                Toast.makeText(this, "Сначала запусти плавающую кнопку", Toast.LENGTH_LONG).show();
                return;
            }
            OverlayService.requestCalibration();
            Toast.makeText(this, "Держи телефон неподвижно ~1 сек...", Toast.LENGTH_LONG).show();
            finish();
        });
        findViewById(R.id.btnToggle).setOnClickListener(v -> {
            GyroAimService.toggle();
            OverlayService.refreshUi();
            render();
        });
        findViewById(R.id.btnClose).setOnClickListener(v -> finish());
    }

    private void render() {
        ((TextView) findViewById(R.id.controlStatus)).setText(
                "Гиро: " + (GyroAimService.isEnabled() ? "ВКЛ" : "пауза")
                        + "  ·  X " + (prefs.getBoolean("invert_x", false) ? "инв." : "обычн.")
                        + "  ·  Y " + (prefs.getBoolean("invert_y", true) ? "инв." : "обычн."));
        ((TextView) findViewById(R.id.btnToggle)).setText(
                GyroAimService.isEnabled() ? "Пауза" : "Включить гиро");
    }
}
