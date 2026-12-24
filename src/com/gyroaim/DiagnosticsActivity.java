package com.gyroaim;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

public class DiagnosticsActivity extends Activity implements SensorEventListener {

    private TextView infoText;
    private SensorManager sensorManager;
    private Sensor gyro;
    private long lastUiMs = 0;
    private float lastX, lastY, lastZ;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long pulseToken = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_diagnostics);
        infoText = findViewById(R.id.diagText);

        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        gyro = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) : null;

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnRestartService).setOnClickListener(v -> {
            getSharedPreferences("gyroaim", MODE_PRIVATE)
                    .edit().putBoolean("autostart_overlay", true).apply();
            stopService(new Intent(this, OverlayService.class));
            Intent i = new Intent(this, OverlayService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i);
            else startService(i);
            Toast.makeText(this, "Сервис перезапущен", Toast.LENGTH_SHORT).show();
            handler.postDelayed(this::renderStatic, 400);
        });
        findViewById(R.id.btnCalibrate).setOnClickListener(v -> {
            if (!OverlayService.isRunning()) {
                Toast.makeText(this, "Сначала запусти плавающую кнопку", Toast.LENGTH_LONG).show();
                return;
            }
            OverlayService.requestCalibration();
            Toast.makeText(this, "Держи телефон неподвижно ~1 сек...", Toast.LENGTH_LONG).show();
        });
        findViewById(R.id.btnResetBias).setOnClickListener(v -> {
            SharedPreferences.Editor e = getSharedPreferences("gyroaim", MODE_PRIVATE).edit();
            e.putFloat("bias_x", 0f).putFloat("bias_y", 0f).putFloat("bias_z", 0f);
            e.apply();
            OverlayService.resetBias();
            OverlayService.refreshUi();
            Toast.makeText(this, "Смещение гироскопа сброшено", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.btnTestPulse).setOnClickListener(v -> schedulePulse(80f, 0f, "вправо"));
        findViewById(R.id.btnTestPulseUp).setOnClickListener(v -> schedulePulse(0f, -80f, "вверх"));
        findViewById(R.id.btnBindWindow).setOnClickListener(v -> bindCurrentWindow());
        renderStatic();
    }

    /** Remember the currently active package as a valid game (key for unofficial builds). */
    private void bindCurrentWindow() {
        String pkg = GyroAimService.getForegroundPackage();
        if (pkg == null || pkg.isEmpty()) {
            Toast.makeText(this, "Активное окно пока не определено — открой игру и повтори", Toast.LENGTH_LONG).show();
            return;
        }
        SharedPreferences prefs = getSharedPreferences("gyroaim", MODE_PRIVATE);
        String updated = TargetMatcher.addCandidate(prefs.getString("candidate_packages", ""), pkg);
        prefs.edit().putString("candidate_packages", updated).apply();
        OverlayService.refreshUi();
        renderStatic();
        Toast.makeText(this, "Окно привязано как игра: " + pkg, Toast.LENGTH_LONG).show();
    }

    /** Give the user 3 seconds to switch to Minecraft before sending a test swipe. */
    private void schedulePulse(final float dx, final float dy, final String label) {
        if (!GyroAimService.isConnected()) {
            Toast.makeText(this, "Сначала включи Gyro Aim в Спец. возможностях", Toast.LENGTH_LONG).show();
            return;
        }
        if (!GyroAimService.isEnabled()) {
            GyroAimService.setEnabled(true);
            OverlayService.refreshUi();
        }
        final long token = ++pulseToken;
        Toast.makeText(this, "Через 3 секунды свайп " + label + " — переключись в Minecraft", Toast.LENGTH_LONG).show();
        handler.postDelayed(() -> {
            if (token != pulseToken) return;
            GyroAimService.enqueueSwipeForced(dx, dy);
            Toast.makeText(this, "Импульс " + label + " отправлен. Если камера повернулась не в ту сторону — включи инверсию в настройках.", Toast.LENGTH_LONG).show();
        }, 3000);
    }

    @Override
    protected void onDestroy() {
        pulseToken++;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void renderStatic() {
        SharedPreferences p = getSharedPreferences("gyroaim", MODE_PRIVATE);
        String s = "Диагностика Gyro Aim\n\n";
        s += "• Гироскоп (TYPE_GYROSCOPE): " + (gyro != null ? "✅ есть" : "❌ нет (работает совм. датчик)") + "\n";
        s += "• Спец. возможности: " + (GyroAimService.isConnected() ? "✅ подключено" : "❌ не подключено") + "\n";
        s += "• Сервис оверлея: " + (OverlayService.isRunning() ? "✅ запущен" : "❌ остановлен") + "\n";
        s += "• Гиро: " + (GyroAimService.isEnabled() ? "✅ ВКЛ" : "⏸ пауза") + "\n";
        s += "• Активное окно (пакет): " + (GyroAimService.getForegroundPackage().isEmpty()
                ? "неизвестно" : GyroAimService.getForegroundPackage()) + "\n";
        s += "• Целевая игра: " + (GyroAimService.getTargetPackage().isEmpty()
                ? "авто-поиск" : GyroAimService.getTargetPackage()) + "\n";
        s += "• Найдено кандидатов: " + (GyroAimService.getCandidatePackages().isEmpty()
                ? "0 (нажми «Выбрать игру»)" : String.valueOf(GyroAimService.getCandidatePackages().split(",").length)) + "\n";
        s += "• Игра в фокусе: " + (GyroAimService.isMinecraftForeground() ? "✅ да" : "нет") + "\n";
        s += "• Сохранённое смещение: " + String.format("%.4f / %.4f / %.4f",
                p.getFloat("bias_x", 0f), p.getFloat("bias_y", 0f), p.getFloat("bias_z", 0f)) + "\n";
        s += "• Чувствительность: " + String.format("%.1fx (X %.1fx, Y %.1fx)",
                p.getFloat("sensitivity", 1f), p.getFloat("sens_x", 1f), p.getFloat("sens_y", 1f)) + "\n";
        s += "• Мёртвая зона: " + String.format("%.2f", p.getFloat("deadzone", 0.08f)) + "\n";
        s += "• Сглаживание: " + String.format("%.2f", p.getFloat("smoothing", 0.55f)) + "\n";
        int axis = p.getInt("axis_mode", 0);
        s += "• Оси: " + (axis == 1 ? "только поворот" : (axis == 2 ? "только наклон" : "оба")) + "\n";
        int rate = p.getInt("sensor_rate", 1);
        s += "• Опрос датчика: " + (rate == 2 ? "макс." : (rate == 0 ? "экономный" : "игровой")) + "\n";
        s += "• Ориентация экрана: " + rotationName() + "\n\n";
        s += GyroAimService.getStats() + "\n\n";
        s += "Живые показания гироскопа (рад/с):\n";
        infoText.setText(s);
    }

    private String rotationName() {
        try {
            Display d = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? getDisplay()
                    : ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay();
            if (d == null) return "?";
            switch (d.getRotation()) {
                case Surface.ROTATION_90: return "90° (ландшафт)";
                case Surface.ROTATION_180: return "180°";
                case Surface.ROTATION_270: return "270° (ландшафт)";
                default: return "0° (портрет)";
            }
        } catch (Exception e) { return "?"; }
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderStatic();
        if (gyro != null && sensorManager != null) {
            sensorManager.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    @Override
    protected void onPause() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onPause();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_GYROSCOPE) return;
        lastX = event.values[0]; lastY = event.values[1]; lastZ = event.values[2];
        long now = System.currentTimeMillis();
        if (now - lastUiMs < 100) return;
        lastUiMs = now;
        String base = infoText.getText().toString();
        int idx = base.indexOf("Живые показания гироскопа (рад/с):\n");
        if (idx < 0) return;
        String prefix = base.substring(0, idx + "Живые показания гироскопа (рад/с):\n".length());
        SharedPreferences p = getSharedPreferences("gyroaim", MODE_PRIVATE);
        float bx = p.getFloat("bias_x", 0f), by = p.getFloat("bias_y", 0f), bz = p.getFloat("bias_z", 0f);
        String body = String.format("X: %+.4f  (пост %+.4f)\nY: %+.4f  (пост %+.4f)\nZ: %+.4f  (пост %+.4f)\n\nДля ручной калибровки нажми «Калибровать смещение» (вне игры).",
                lastX, lastX - bx, lastY, lastY - by, lastZ, lastZ - bz);
        infoText.setText(prefix + body);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
