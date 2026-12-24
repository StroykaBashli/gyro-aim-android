package com.gyroaim;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class OverlayService extends Service implements SensorEventListener {

    private static final String CHANNEL_ID = "gyro_aim_channel";
    private static OverlayService instance;
    private WindowManager windowManager;
    private TextView bubble;
    private WindowManager.LayoutParams params;
    private SensorManager sensorManager;
    private Sensor gyroSensor;
    private Sensor rotationSensor;
    private boolean usingRotationFallback = false;

    private long lastTimestampNs = 0;
    private float smoothDx = 0f;
    private float smoothDy = 0f;
    private long lastDispatchMs = 0;
    private long lastTapTime = 0;

    // rotation-vector fallback state
    private final float[] rotationMatrix = new float[9];
    private final float[] latestRotation = new float[9];
    private boolean hasRotationMatrix = false;
    private final float[] orientation = new float[3];
    private float lastYawDeg = 0f;
    private float lastPitchDeg = 0f;
    private boolean hasLastOrientation = false;

    // bias calibration
    private boolean calibrating = false;
    private final List<float[]> calibrationSamples = new ArrayList<>();
    private long calibrationStartMs = 0;
    private boolean calibrationRestoreEnabled = true;

    // automatic stationary bias calibration at start / when enabling gyro
    private boolean autoCalibrating = false;
    private int autoCalibAttempts = 0;
    private final List<float[]> autoCalibSamples = new ArrayList<>();
    private long autoCalibStartMs = 0;
    private final List<float[]> driftSamples = new ArrayList<>();
    private long lastDriftUpdateMs = 0;
    private float lastYawRate = 0f;
    private float lastPitchRate = 0f;

    // settings
    private float sensitivity = 1.0f;
    private float sensX = 1.0f;
    private float sensY = 1.0f;
    private float smoothing = 0.55f;
    private float deadzone = 0.08f;
    private boolean invertX = false;
    private boolean invertY = false;
    private boolean onlyInMinecraft = true;
    private String targetPackage = "";
    private String candidatePackages = "";
    private boolean autoEnableInMinecraft = true;
    private float swipeAreaX = 0.68f;
    private float swipeAreaY = 0.48f;
    private float[] bias = new float[]{0f, 0f, 0f};
    private boolean nonlinearEnabled = true;
    private float gainPrecision = 0.70f;
    private float gainBoost = 1.60f;
    private float gainKnee = 60f;
    private float durationScale = 1.0f;
    private boolean shortSteps = false;
    private int lastDisplayRotation = -1;
    private int axisMode = GyroMath.AXIS_BOTH;
    private int sensorRate = SensorManager.SENSOR_DELAY_GAME;
    private long lastSensorEventMs = 0;

    private boolean screenReceiverRegistered = false;
    private boolean pausedByScreenOff = false;
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String a = intent != null ? intent.getAction() : "";
            if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                if (GyroAimService.isEnabled()) {
                    pausedByScreenOff = true;
                    GyroAimService.setEnabled(false);
                    resetMotionState();
                }
            } else if (Intent.ACTION_SCREEN_ON.equals(a) && pausedByScreenOff) {
                pausedByScreenOff = false;
                GyroAimService.setEnabled(true);
                updateBubbleText();
                updateNotification();
            }
        }
    };

    private final Handler handler = new Handler(Looper.getMainLooper());

    public static boolean isRunning() { return instance != null; }

    /** Persist an adaptive swipe zone chosen after cancelled gestures. */
    public static void saveZone(float x, float y) {
        OverlayService svc = instance;
        if (svc != null) {
            svc.getSharedPreferences("gyroaim", MODE_PRIVATE).edit()
                    .putFloat("area_x", x).putFloat("area_y", y).apply();
            GyroAimService.applySettings(svc.onlyInMinecraft, svc.autoEnableInMinecraft,
                    svc.swipeAreaX, svc.swipeAreaY, svc.durationScale, svc.shortSteps,
                    svc.targetPackage, svc.candidatePackages);
        }
    }

    /** Called when the player returns to the game: allow one more auto-calibration attempt. */
    public static void notifyGameEntered() {
        OverlayService svc = instance;
        if (svc != null && !svc.autoCalibrating && !svc.calibrating) {
            svc.autoCalibAttempts = 0;
        }
    }

    /** Reset bias both in memory and in storage (diagnostics button). */
    public static void resetBias() {
        OverlayService svc = instance;
        if (svc != null) {
            svc.bias = new float[3];
            svc.driftSamples.clear();
            svc.autoCalibAttempts = 0;
        }
    }

    public static boolean isCalibrating() {
        OverlayService svc = instance;
        return svc != null && (svc.calibrating || svc.autoCalibrating);
    }

    /** Start manual bias calibration from the notification or another component. */
    public static void requestCalibration() {
        OverlayService svc = instance;
        if (svc != null) svc.handler.post(() -> svc.startBiasCalibration());
    }

    public static void refreshUi() {
        OverlayService svc = instance;
        if (svc != null) {
            svc.handler.post(() -> {
                svc.loadSettings();
                svc.updateBubbleText();
                svc.updateNotification();
            });
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        startForegroundCompat();
        loadSettings();
        createBubble();
        startSensors();
        registerScreenReceiver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        loadSettings();
        updateBubbleText();
        updateNotification();
        return START_STICKY;
    }

    private void registerScreenReceiver() {
        if (screenReceiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(screenReceiver, f);
            screenReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    private void startForegroundCompat() {
        Notification n = buildNotification();
        startForeground(1, n);
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(1, buildNotification());
    }

    private Notification buildNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Gyro Aim", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Gyro Aim активен");
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(channel);
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent togglePi = PendingIntent.getBroadcast(this, 1,
                new Intent(this, GyroControlReceiver.class).setAction(GyroControlReceiver.ACTION_TOGGLE), flags);
        PendingIntent stopPi = PendingIntent.getBroadcast(this, 2,
                new Intent(this, GyroControlReceiver.class).setAction(GyroControlReceiver.ACTION_STOP), flags);

        String status = GyroAimService.isEnabled() ? "Гиро: ВКЛ" : "Гиро: пауза";
        if (!GyroAimService.isConnected()) status += " (включи спец. возможности)";

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        // Android shows at most 3 compact actions: keep the most important ones visible.
        // Direction flips and calibration live in the "Управление" popup.
        PendingIntent controlsPi = PendingIntent.getActivity(this, 3,
                new Intent(this, GyroControlActivity.class), flags);

        b.setContentTitle("Gyro Aim · " + status)
         .setContentText("Наклоняй телефон, чтобы поворачивать камеру в Minecraft")
         .setSmallIcon(android.R.drawable.ic_menu_compass)
         .setOngoing(true)
         .addAction(android.R.drawable.ic_media_play, GyroAimService.isEnabled() ? "Пауза" : "ВКЛ", togglePi)
         .addAction(android.R.drawable.ic_menu_manage, "Управление", controlsPi)
         .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Стоп", stopPi);
        return b.build();
    }

    /** Scan installed apps by launcher label so repackaged Minecraft is found even with an odd package name. */
    private void detectGameCandidates(SharedPreferences prefs) {
        try {
            android.content.pm.PackageManager pm = getPackageManager();
            StringBuilder found = new StringBuilder();
            for (android.content.pm.ApplicationInfo app : pm.getInstalledApplications(0)) {
                if ((app.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) continue;
                String label = app.loadLabel(pm).toString();
                if (TargetMatcher.looksLikeMinecraft(label, app.packageName)) {
                    if (found.length() > 0) found.append(',');
                    found.append(app.packageName);
                }
            }
            String csv = found.toString();
            if (!csv.equals(prefs.getString("candidate_packages", ""))) {
                prefs.edit().putString("candidate_packages", csv).apply();
            }
        } catch (Exception ignored) {}
    }

    private void loadSettings() {
        SharedPreferences prefs = getSharedPreferences("gyroaim", MODE_PRIVATE);
        sensitivity = prefs.getFloat("sensitivity", 1.0f);
        sensX = prefs.getFloat("sens_x", 1.0f);
        sensY = prefs.getFloat("sens_y", 1.0f);
        smoothing = GyroMath.clamp(prefs.getFloat("smoothing", 0.55f), 0.05f, 1.0f);
        deadzone = prefs.getFloat("deadzone", 0.08f);
        invertX = prefs.getBoolean("invert_x", false);
        invertY = prefs.getBoolean("invert_y", true); // Minecraft touch drags the world: swipe up = look down
        detectGameCandidates(prefs);
        onlyInMinecraft = prefs.getBoolean("only_mc", true);
        targetPackage = prefs.getString("target_package", "");
        candidatePackages = prefs.getString("candidate_packages", "");
        autoEnableInMinecraft = prefs.getBoolean("auto_mc", true);
        swipeAreaX = prefs.getFloat("area_x", 0.68f);
        swipeAreaY = prefs.getFloat("area_y", 0.48f);
        float bx = prefs.getFloat("bias_x", 0f);
        float by = prefs.getFloat("bias_y", 0f);
        float bz = prefs.getFloat("bias_z", 0f);
        bias = GyroCalibration.clampBias(new float[]{bx, by, bz}, 0.5f);
        nonlinearEnabled = prefs.getBoolean("nonlinear", true);
        gainPrecision = prefs.getFloat("gain_precision", 0.70f);
        gainBoost = prefs.getFloat("gain_boost", 1.60f);
        durationScale = prefs.getFloat("gesture_duration", 1.0f);
        shortSteps = prefs.getBoolean("short_steps", false);
        axisMode = prefs.getInt("axis_mode", GyroMath.AXIS_BOTH);
        int ratePref = prefs.getInt("sensor_rate", 1);
        int newRate = ratePref == 2 ? SensorManager.SENSOR_DELAY_FASTEST
                : (ratePref == 0 ? SensorManager.SENSOR_DELAY_NORMAL : SensorManager.SENSOR_DELAY_GAME);
        if (sensorManager != null && newRate != sensorRate) {
            sensorRate = newRate;
            registerSensors();
        } else {
            sensorRate = newRate;
        }
        GyroAimService.applySettings(onlyInMinecraft, autoEnableInMinecraft, swipeAreaX, swipeAreaY,
                durationScale, shortSteps, targetPackage, candidatePackages);
    }

    private void createBubble() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        bubble = new TextView(this);
        updateBubbleText();

        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(13f);
        bubble.setPadding(dp(14), dp(10), dp(14), dp(10));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(22));
        bg.setColor(Color.parseColor("#CC1565C0"));
        bg.setStroke(dp(2), Color.parseColor("#FFFFFFFF"));
        bubble.setBackground(bg);
        bubble.setElevation(dp(6));

        int type;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            type = WindowManager.LayoutParams.TYPE_PHONE;
        }

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        SharedPreferences pp = getSharedPreferences("gyroaim", MODE_PRIVATE);
        params.x = pp.getInt("bubble_x", 40);
        params.y = pp.getInt("bubble_y", 260);

        bubble.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float initialTouchX;
            private float initialTouchY;
            private long touchDownTime;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        touchDownTime = System.currentTimeMillis();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (event.getRawX() - initialTouchX);
                        int dy = (int) (event.getRawY() - initialTouchY);
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) moved = true;
                        if (moved) {
                            params.x = initialX + dx;
                            params.y = initialY + dy;
                            try { windowManager.updateViewLayout(bubble, params); } catch (Exception ignored) {}
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        getSharedPreferences("gyroaim", MODE_PRIVATE).edit()
                                .putInt("bubble_x", params.x)
                                .putInt("bubble_y", params.y)
                                .apply();
                        long dt = System.currentTimeMillis() - touchDownTime;
                        if (!moved) {
                            if (dt > 700) {
                                Toast.makeText(OverlayService.this, "Gyro Aim выключен", Toast.LENGTH_SHORT).show();
                                stopSelf();
                            } else {
                                long now = System.currentTimeMillis();
                                if (now - lastTapTime < 350) {
                                    lastTapTime = 0;
                                    startBiasCalibration();
                                } else {
                                    lastTapTime = now;
                                    final long thisTap = now;
                                    handler.postDelayed(() -> {
                                        if (lastTapTime == thisTap) {
                                            lastTapTime = 0;
                                            GyroAimService.toggle();
                                            loadSettings();
                                            updateBubbleText();
                                            updateNotification();
                                            resetMotionState();
                                            if (GyroAimService.isEnabled() && !GyroAimService.isConnected()) {
                                                Toast.makeText(OverlayService.this, "Включи Gyro Aim в Спец. возможностях (иначе не будет поворота)", Toast.LENGTH_LONG).show();
                                            }
                                        }
                                    }, 300);
                                }
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(bubble, params);
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка overlay: " + e.getMessage(), Toast.LENGTH_LONG).show();
            stopSelf();
        }
    }

    private void startBiasCalibration() {
        if (gyroSensor == null) {
            Toast.makeText(this, "Калибровка смещения доступна только при наличии гироскопа", Toast.LENGTH_LONG).show();
            return;
        }
        // Cancel any running auto-calibration so it cannot overwrite the fresh manual bias.
        autoCalibrating = false;
        autoCalibSamples.clear();
        calibrating = true;
        calibrationSamples.clear();
        calibrationStartMs = System.currentTimeMillis();
        calibrationRestoreEnabled = GyroAimService.isEnabled();
        GyroAimService.setEnabled(false);
        updateBubbleText();
        updateNotification();
        Toast.makeText(this, "Калибровка: держи телефон НЕПОДВИЖНО ~1 сек...", Toast.LENGTH_SHORT).show();
        // Live sample counter so the player can see calibration is actually collecting data.
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (!calibrating) return;
                updateBubbleText();
                handler.postDelayed(this, 180);
            }
        }, 180);
        handler.postDelayed(() -> finishBiasCalibration(), 1100);
    }

    private void startAutoCalibration() {
        autoCalibrating = true;
        autoCalibAttempts++;
        autoCalibSamples.clear();
        autoCalibStartMs = System.currentTimeMillis();
        resetMotionState();
        updateBubbleText();
    }

    private void collectAutoCalibration(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_GYROSCOPE) return;
        long elapsed = System.currentTimeMillis() - autoCalibStartMs;
        if (elapsed > 150 && GyroCalibration.isStationary(event.values, 0.12f)) {
            autoCalibSamples.add(new float[]{event.values[0], event.values[1], event.values[2]});
        }
        if (autoCalibSamples.size() >= 25 || elapsed >= 900) {
            finishAutoCalibration();
        }
    }

    private void finishAutoCalibration() {
        autoCalibrating = false;
        float[][] samples = autoCalibSamples.toArray(new float[0][]);
        if (GyroCalibration.isStableWindow(samples, 8, 0.30f)) {
            float[] newBias = GyroCalibration.clampBias(
                    GyroCalibration.computeBias(samples, 0.15f), 0.35f);
            bias = newBias;
            getSharedPreferences("gyroaim", MODE_PRIVATE).edit()
                    .putFloat("bias_x", newBias[0])
                    .putFloat("bias_y", newBias[1])
                    .putFloat("bias_z", newBias[2])
                    .apply();
            logBias(newBias, samples.length);
        }
        resetMotionState();
        updateBubbleText();
    }

    private void logBias(float[] b, int count) {
        GyroAimService.logGesture(String.format("калибр bias %.3f/%.3f/%.3f (%d)", b[0], b[1], b[2], count));
    }

    private void finishBiasCalibration() {
        calibrating = false;
        float[][] samples = calibrationSamples.toArray(new float[0][]);
        boolean stable = GyroCalibration.isStableWindow(samples, 8, 0.30f);
        if (stable) {
            float[] newBias = GyroCalibration.clampBias(GyroCalibration.computeBias(samples, 0.25f), 0.5f);
            bias = newBias;
            SharedPreferences.Editor e = getSharedPreferences("gyroaim", MODE_PRIVATE).edit();
            e.putFloat("bias_x", newBias[0]);
            e.putFloat("bias_y", newBias[1]);
            e.putFloat("bias_z", newBias[2]);
            e.apply();
            logBias(newBias, samples.length);
        } else {
            GyroAimService.logGesture(String.format("калибр отклонён (нестабильно, выборок: %d)", samples.length));
        }
        resetMotionState();
        GyroAimService.setEnabled(calibrationRestoreEnabled);
        updateBubbleText();
        updateNotification();
        Toast.makeText(this, stable
                ? String.format("Калибровка готова (выборок: %d)", samples.length)
                : "Калибровка не выполнена: держи телефон неподвижнее ~1 сек", Toast.LENGTH_LONG).show();
    }

    private void updateBubbleText() {
        boolean on = GyroAimService.isEnabled();
        boolean connected = GyroAimService.isConnected();
        String mode = usingRotationFallback ? " (совм.)" : "";
        if (calibrating) {
            bubble.setText("🌀 КАЛИБРОВКА\nвыборок: " + calibrationSamples.size() + " · не двигай");
        } else if (autoCalibrating) {
            bubble.setText("🌀 АВТО-КАЛИБР\nвыборок: " + autoCalibSamples.size());
        } else if (on && !connected) {
            bubble.setText("🌀 ГИРО: ВКЛ" + mode + "\n⚠ нет спец. возможностей");
        } else if (on) {
            bubble.setText("🌀 ГИРО: ВКЛ" + mode + "\nтап-пауза | 2x-калибр | держ-закрыть");
        } else {
            bubble.setText("🌀 ГИРО: ВЫКЛ" + mode + "\nтап-вкл | 2x-калибр | держ-закрыть");
        }
        GradientDrawable bg = (GradientDrawable) bubble.getBackground();
        if (bg != null) {
            if (calibrating || autoCalibrating) bg.setColor(Color.parseColor("#CC6A1B9A"));
            else if (on && !connected) bg.setColor(Color.parseColor("#CCB26A00"));
            else if (on) bg.setColor(Color.parseColor("#D02E7D32"));
            else bg.setColor(Color.parseColor("#CC1565C0"));
        }
    }

    private void startSensors() {
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager == null) return;
        registerSensors();
    }

    private void registerSensors() {
        if (sensorManager == null) return;
        sensorManager.unregisterListener(this);
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (rotationSensor == null) rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (rotationSensor != null) {
            sensorManager.registerListener(this, rotationSensor, sensorRate);
        }

        gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if (gyroSensor != null) {
            sensorManager.registerListener(this, gyroSensor, sensorRate);
            usingRotationFallback = false;
        } else if (rotationSensor != null) {
            usingRotationFallback = true;
        } else {
            handler.post(() -> {
                if (bubble != null) bubble.setText("🌀 Нет гироскопа\nв устройстве");
            });
        }
        updateBubbleText();
    }

    private void resetMotionState() {
        lastTimestampNs = 0;
        smoothDx = 0f;
        smoothDy = 0f;
        lastYawRate = 0f;
        lastPitchRate = 0f;
        driftSamples.clear();
        hasLastOrientation = false;
        lastDisplayRotation = getDisplayRotation();
    }

    private int getDisplayRotation() {
        try {
            Display display;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display = getDisplay();
            else {
                WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                display = wm != null ? wm.getDefaultDisplay() : null;
            }
            if (display == null) return Surface.ROTATION_0;
            switch (display.getRotation()) {
                case Surface.ROTATION_90: return 1;
                case Surface.ROTATION_180: return 2;
                case Surface.ROTATION_270: return 3;
                case Surface.ROTATION_0:
                default: return 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        // Manual calibration temporarily disables gyro output; still collect gyro samples.
        boolean sensorOnly = calibrating && GyroAimService.isConnected();
        if (!sensorOnly && (!GyroAimService.isEnabled() || !GyroAimService.isConnected())) {
            resetMotionState();
            if (!GyroAimService.isEnabled()) autoCalibAttempts = 0;
            return;
        }
        if (sensorOnly) {
            if (event.sensor.getType() == Sensor.TYPE_GYROSCOPE
                    && System.currentTimeMillis() - calibrationStartMs > 150) {
                calibrationSamples.add(new float[]{event.values[0], event.values[1], event.values[2]});
            }
            return;
        }
        if (gyroSensor != null && !autoCalibrating && !calibrating && autoCalibAttempts < 3) {
            startAutoCalibration();
        }
        if (autoCalibrating) {
            collectAutoCalibration(event);
            return;
        }
        if (calibrating) return;
        long nowMs = System.currentTimeMillis();
        if (lastSensorEventMs != 0 && nowMs - lastSensorEventMs > 1000) resetMotionState();
        lastSensorEventMs = nowMs;
        if (nowMs - lastDispatchMs > 1000) loadSettings();

        if (event.sensor.getType() == Sensor.TYPE_GAME_ROTATION_VECTOR
                || event.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
            System.arraycopy(rotationMatrix, 0, latestRotation, 0, 9);
            hasRotationMatrix = true;
            if (usingRotationFallback) handleRotationVector(event);
        } else if (event.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
            handleGyro(event);
        }
    }

    private void handleGyro(SensorEvent event) {
        if (lastTimestampNs == 0) {
            lastTimestampNs = event.timestamp;
            return;
        }
        float dt = GyroMath.sanitizeDt(event.timestamp - lastTimestampNs);
        lastTimestampNs = event.timestamp;

        float[] corrected = GyroCalibration.subtractBias(event.values, bias);
        if (GyroCalibration.isStationary(corrected, 0.03f)) {
            driftSamples.add(new float[]{event.values[0], event.values[1], event.values[2]});
            if (driftSamples.size() >= 60 && System.currentTimeMillis() - lastDriftUpdateMs > 4000) {
                updateSlowDrift();
            }
        } else {
            driftSamples.clear();
        }
        int displayRotation = getDisplayRotation();
        if (lastDisplayRotation != -1 && displayRotation != lastDisplayRotation) {
            // Screen rotated while playing: drop stale integration state.
            resetMotionState();
        }
        lastDisplayRotation = displayRotation;
        float yawRateRaw;
        float pitchRateRaw;
        if (hasRotationMatrix) {
            // True world-vertical yaw + display-horizontal pitch, independent of phone tilt/rotation.
            yawRateRaw = GyroFusion.worldYawRate(latestRotation, corrected);
            pitchRateRaw = GyroFusion.displayPitchRate(corrected, displayRotation);
        } else {
            float[] mapped = GyroFusion.fallbackYawPitch(corrected, displayRotation);
            yawRateRaw = mapped[0];
            pitchRateRaw = mapped[1];
        }
        float[] guarded = GyroMath.limitRateStep(yawRateRaw, pitchRateRaw,
                lastYawRate, lastPitchRate, 3.5f);
        lastYawRate = guarded[0];
        lastPitchRate = guarded[1];
        float yawRate = GyroMath.applyDeadzone(guarded[0], deadzone);
        float pitchRate = GyroMath.applyDeadzone(guarded[1], deadzone);

        if (yawRate == 0f && pitchRate == 0f) {
            smoothDx = GyroMath.smooth(smoothDx, 0f, 0.3f);
            smoothDy = GyroMath.smooth(smoothDy, 0f, 0.3f);
            return;
        }

        float pxPerDegreeBase = 14.0f;
        float gain = sensitivity;
        if (nonlinearEnabled) {
            float absRateDeg = (float) Math.toDegrees((double) Math.hypot(yawRate, pitchRate));
            gain *= GyroMath.nonlinearGain(absRateDeg, gainPrecision, gainBoost, gainKnee);
        }
        float[] swipe = GyroMath.ratesToSwipe(yawRate, pitchRate, dt, gain, pxPerDegreeBase, invertX, invertY);
        float dx = swipe[0] * sensX;
        float dy = swipe[1] * sensY;

        smoothDx = GyroMath.smooth(smoothDx, dx, smoothing);
        smoothDy = GyroMath.smooth(smoothDy, dy, smoothing);

        if (Math.abs(smoothDx) < 0.3f && Math.abs(smoothDy) < 0.3f) return;

        lastDispatchMs = System.currentTimeMillis();
        float[] axes = GyroMath.selectAxes(smoothDx, smoothDy, axisMode);
        GyroAimService.enqueueSwipe(axes[0], axes[1]);
        smoothDx *= 0.35f;
        smoothDy *= 0.35f;
    }

    /** Slowly correct residual bias while the phone is completely still (thermal drift). */
    private void updateSlowDrift() {
        float[][] samples = driftSamples.toArray(new float[0][]);
        driftSamples.clear();
        lastDriftUpdateMs = System.currentTimeMillis();
        if (samples.length < 60) return;
        float[] measured = GyroCalibration.computeBias(samples, 0.08f);
        float[] updated = GyroCalibration.clampBias(
                GyroCalibration.trackBias(bias, measured, 0.10f), 0.35f);
        float delta = Math.max(Math.abs(updated[0] - bias[0]),
                Math.max(Math.abs(updated[1] - bias[1]), Math.abs(updated[2] - bias[2])));
        if (delta > 0.0015f) {
            bias = updated;
            getSharedPreferences("gyroaim", MODE_PRIVATE).edit()
                    .putFloat("bias_x", updated[0])
                    .putFloat("bias_y", updated[1])
                    .putFloat("bias_z", updated[2])
                    .apply();
            GyroAimService.logGesture(String.format("дрейф bias %.3f/%.3f/%.3f",
                    updated[0], updated[1], updated[2]));
        }
    }

    private void handleRotationVector(SensorEvent event) {
        float[] remapped = new float[9];
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
        int displayRotation = getDisplayRotation();
        try {
            switch (displayRotation) {
                case 1:
                    SensorManager.remapCoordinateSystem(rotationMatrix, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, remapped);
                    break;
                case 2:
                    SensorManager.remapCoordinateSystem(rotationMatrix, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, remapped);
                    break;
                case 3:
                    SensorManager.remapCoordinateSystem(rotationMatrix, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, remapped);
                    break;
                case 0:
                default:
                    System.arraycopy(rotationMatrix, 0, remapped, 0, 9);
                    break;
            }
        } catch (Exception e) {
            System.arraycopy(rotationMatrix, 0, remapped, 0, 9);
        }
        SensorManager.getOrientation(remapped, orientation);
        float yawDeg = (float) Math.toDegrees(orientation[0]);
        float pitchDeg = (float) Math.toDegrees(orientation[1]);

        if (!hasLastOrientation) {
            lastYawDeg = yawDeg;
            lastPitchDeg = pitchDeg;
            hasLastOrientation = true;
            return;
        }

        float dyaw = GyroMath.angleDelta(yawDeg, lastYawDeg);
        float dpitch = pitchDeg - lastPitchDeg;
        lastYawDeg = yawDeg;
        lastPitchDeg = pitchDeg;
        float[] guarded = GyroMath.limitRateStep(dyaw, dpitch, lastYawRate, lastPitchRate, 40f);
        lastYawRate = guarded[0];
        lastPitchRate = guarded[1];
        dyaw = guarded[0];
        dpitch = guarded[1];

        float dzDeg = deadzone * 2.0f;
        dyaw = GyroMath.applyDeadzone(dyaw, dzDeg);
        dpitch = GyroMath.applyDeadzone(dpitch, dzDeg);
        if (dyaw == 0f && dpitch == 0f) return;

        float pxPerDegreeBase = 14.0f;
        float dx = -dyaw * pxPerDegreeBase * sensitivity * sensX;
        float dy = -dpitch * pxPerDegreeBase * sensitivity * sensY;
        if (invertX) dx = -dx;
        if (invertY) dy = -dy;

        lastDispatchMs = System.currentTimeMillis();
        float[] axes = GyroMath.selectAxes(dx, dy, axisMode);
        GyroAimService.enqueueSwipe(axes[0], axes[1]);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    @Override
    public void onDestroy() {
        instance = null;
        if (screenReceiverRegistered) {
            try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
            screenReceiverRegistered = false;
        }
        if (sensorManager != null) sensorManager.unregisterListener(this);
        if (windowManager != null && bubble != null) {
            try { windowManager.removeView(bubble); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
