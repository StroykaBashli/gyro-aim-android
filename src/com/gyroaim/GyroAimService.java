package com.gyroaim;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Path;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;

public class GyroAimService extends AccessibilityService {

    public static final String MINECRAFT_PACKAGE = "com.mojang.minecraftpe";

    private static GyroAimService instance = null;
    private static boolean enabled = true;
    private static volatile boolean gestureBusy = false;
    private static float pendingDx = 0f;
    private static float pendingDy = 0f;
    private static long lastGestureMs = 0L;
    private static long gestureStartMs = 0L;
    private static long dispatchedCount = 0L;
    private static long droppedBusyCount = 0L;
    private static long watchdogResetCount = 0L;
    private static long completedCount = 0L;
    private static long cancelledCount = 0L;
    private static int cancelStreak = 0;
    private static long cancelStreakStartMs = 0L;
    private static float gestureDurationBoost = 1f;
    private static int minGestureGapMs = 12;
    private static long lastAutoStartAttemptMs = 0L;
    private static long autoStartWindowStartMs = 0L;
    private static int autoStartAttempts = 0;
    private static final java.util.ArrayDeque<String> gestureLog = new java.util.ArrayDeque<>();

    // Settings controlled by preferences / notification actions
    private static boolean onlyInMinecraft = true; // restrict to detected game, candidates auto-scanned
    private static String targetPackage = "";
    private static String candidatePackages = "";
    private static boolean autoEnableInMinecraft = true;
    private static float swipeAreaX = 0.68f;
    private static float swipeAreaY = 0.48f;
    private static float durationScale = 1.0f;
    private static boolean shortSteps = false;

    public static boolean isConnected() { return instance != null; }
    public static boolean isEnabled() { return enabled; }

    public static void setEnabled(boolean v) {
        enabled = v;
        if (!v) {
            synchronized (GyroAimService.class) {
                pendingDx = 0f;
                pendingDy = 0f;
            }
        }
    }

    public static void toggle() { setEnabled(!enabled); }

    /** Drop any in-flight or queued gesture state (service reconnect, screen off/on). */
    public static synchronized void resetGestureState() {
        gestureBusy = false;
        cancelStreak = 0;
        gestureDurationBoost = 1f;
        synchronized (GyroAimService.class) {
            pendingDx = 0f;
            pendingDy = 0f;
        }
    }

    public static void applySettings(boolean onlyMc, boolean autoMc, float areaX, float areaY,
                                     float durScale, boolean shortStepMode, String targetPkg, String candidates) {
        onlyInMinecraft = onlyMc;
        targetPackage = targetPkg == null ? "" : targetPkg.trim();
        candidatePackages = candidates == null ? "" : candidates;
        autoEnableInMinecraft = autoMc;
        swipeAreaX = GyroMath.clamp(areaX, 0.15f, 0.9f);
        swipeAreaY = GyroMath.clamp(areaY, 0.15f, 0.85f);
        durationScale = GyroMath.clamp(durScale, 0.5f, 2.5f);
        shortSteps = shortStepMode;
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        logGesture("спец. возможности подключены");
        minGestureGapMs = detectGestureGapMs();
        resetGestureState();
        refreshForegroundPackage();
        ensureOverlayRunning(this);
    }

    /** Match gesture cadence to the actual panel refresh rate (90 Hz on Redmi Note 12). */
    private int detectGestureGapMs() {
        try {
            android.view.Display d = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? getDisplay()
                    : ((android.view.WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay();
            if (d != null) return DeviceProfile.recommendedGestureIntervalMs(d.getRefreshRate());
        } catch (Exception ignored) {}
        return DeviceProfile.recommendedGestureIntervalMs(60f);
    }

    /**
     * Self-healing: HyperOS 2 can kill the overlay service while a game is running.
     * Bring it back on accessibility events / reconnect, throttled to avoid a restart loop.
     */
    public static void ensureOverlayRunning(android.content.Context ctx) {
        try {
            SharedPreferences p = ctx.getSharedPreferences("gyroaim", MODE_PRIVATE);
            if (!p.getBoolean("autostart_overlay", false)) return;
            if (OverlayService.isRunning()) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    && !android.provider.Settings.canDrawOverlays(ctx)) return;
            long now = System.currentTimeMillis();
            if (now - lastAutoStartAttemptMs < 8000L) return;
            if (now - autoStartWindowStartMs > 60000L) {
                autoStartWindowStartMs = now;
                autoStartAttempts = 0;
            }
            if (autoStartAttempts >= 4) {
                logGesture("автоподъём отключён: слишком частые убийства системой");
                return;
            }
            lastAutoStartAttemptMs = now;
            autoStartAttempts++;
            logGesture("автоподъём сервиса (#" + autoStartAttempts + ")");
            Intent i = new Intent(ctx, OverlayService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(i);
            } else {
                ctx.startService(i);
            }
        } catch (Exception e) {
            logGesture("автоподъём не удался: " + e.getClass().getSimpleName());
        }
    }

    /** Detect current foreground window immediately when the accessibility service connects. */
    public static void refreshForegroundPackage() {
        final GyroAimService svc = instance;
        if (svc == null) return;
        try {
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows = svc.getWindows();
            if (windows != null) {
                for (int i = windows.size() - 1; i >= 0; i--) {
                    android.view.accessibility.AccessibilityWindowInfo w = windows.get(i);
                    if (w == null || w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    android.view.accessibility.AccessibilityNodeInfo root = w.getRoot();
                    if (root != null) {
                        CharSequence pkg = root.getPackageName();
                        if (pkg != null) {
                            setForegroundPackage(pkg.toString());
                            return;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            // Some game screens only emit content-change events after the initial
            // window-state event; keep the foreground flag accurate without flapping.
            CharSequence pkg = event.getPackageName();
            if (pkg != null && TargetMatcher.isGamePackage(pkg.toString(), targetPackage, candidatePackages)) {
                setForegroundPackage(pkg.toString());
            }
            return;
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkg = event.getPackageName();
            if (pkg == null || pkg.length() == 0) {
                // Some fullscreen games emit state changes without a package name;
                // fall back to the interactive window list rather than going stale.
                refreshForegroundPackage();
            } else {
                setForegroundPackage(pkg.toString());
            }
            ensureOverlayRunning(this);
        }
    }

    private static void setForegroundPackage(String packageName) {
        lastForegroundPackage = packageName;
        lastForegroundIsMinecraft = TargetMatcher.isGamePackage(packageName, targetPackage, candidatePackages);
        if (lastForegroundIsMinecraft) {
            if (autoEnableInMinecraft && !enabled && !OverlayService.isCalibrating()) {
                setEnabled(true);
                if (OverlayService.isRunning()) OverlayService.refreshUi();
            }
        } else if (enabled && onlyInMinecraft) {
            // Pause while leaving the game: do not swallow gestures in other apps.
            // Do not permanently disable: user may switch back.
            synchronized (GyroAimService.class) {
                pendingDx = 0f;
                pendingDy = 0f;
            }
        }
    }

    public static boolean isMinecraftForeground() {
        return lastForegroundIsMinecraft;
    }

    public static String getForegroundPackage() {
        return lastForegroundPackage;
    }

    public static String getTargetPackage() {
        return targetPackage;
    }

    public static String getCandidatePackages() {
        return candidatePackages;
    }

    public static String getStats() {
        String log;
        synchronized (GyroAimService.class) {
            StringBuilder sb = new StringBuilder();
            java.util.Iterator<String> it = gestureLog.descendingIterator();
            while (it.hasNext()) sb.append(it.next()).append('\n');
            log = sb.toString();
        }
        return String.format("Жестов отправлено: %d (окончено %d, отменено %d)\n" +
                        "Отброшено (занят): %d\nСбросов watchdog: %d\nЗамедление жеста: %.2fx\nПоследний жест: %d мс назад\n\n" +
                        "Последние жесты:\n%s",
                dispatchedCount, completedCount, cancelledCount,
                droppedBusyCount, watchdogResetCount, gestureDurationBoost,
                lastGestureMs == 0 ? -1 : (System.currentTimeMillis() - lastGestureMs),
                log.isEmpty() ? "пока нет" : log.trim());
    }

    public static void logGesture(String entry) {
        synchronized (GyroAimService.class) {
            gestureLog.addLast(entry);
            while (gestureLog.size() > 8) gestureLog.removeFirst();
        }
    }

    private static volatile boolean lastForegroundIsMinecraft = false;
    private static volatile String lastForegroundPackage = "";

    @Override
    public void onTrimMemory(int level) {
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL) {
            logGesture("система просит память (level " + level + ")");
        }
        super.onTrimMemory(level);
    }

    @Override
    public void onInterrupt() {
        resetGestureState();
    }

    @Override
    public void onDestroy() {
        logGesture("спец. возможности отключены");
        instance = null;
        enabled = false;
        super.onDestroy();
    }

    public static synchronized void enqueueSwipe(float dx, float dy) {
        if (instance == null || !enabled) return;
        if (!TargetMatcher.shouldDispatch(onlyInMinecraft, lastForegroundPackage, targetPackage, candidatePackages)) return;
        addPending(dx, dy);
    }

    /** Diagnostic pulse: ignores the foreground package check (caller chooses timing). */
    public static synchronized void enqueueSwipeForced(float dx, float dy) {
        if (instance == null || !enabled) return;
        addPending(dx, dy);
    }

    private static void addPending(float dx, float dy) {
        pendingDx += dx;
        pendingDy += dy;
        pendingDx = GyroMath.clamp(pendingDx, -220f, 220f);
        pendingDy = GyroMath.clamp(pendingDy, -220f, 220f);
        flushSwipe();
    }

    private static synchronized void flushSwipe() {
        final GyroAimService svc = instance;
        if (svc == null || !enabled) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        long now = System.currentTimeMillis();
        // Watchdog: if Android never called our gesture callback, do not get stuck forever
        if (gestureBusy && now - gestureStartMs > 600) {
            gestureBusy = false;
            watchdogResetCount++;
        }
        if (gestureBusy) {
            droppedBusyCount++;
            return;
        }

        float dx = pendingDx;
        float dy = pendingDy;
        if (Math.abs(dx) < 1.0f && Math.abs(dy) < 1.0f) return;

        if (now - lastGestureMs < minGestureGapMs) return;

        pendingDx = 0f;
        pendingDy = 0f;

        DisplayMetrics dm = svc.getResources().getDisplayMetrics();
        float screenW = dm.widthPixels;
        float screenH = dm.heightPixels;

        float startX = screenW * swipeAreaX;
        float startY = screenH * swipeAreaY;

        float maxMove = Math.min(screenW, screenH) * (shortSteps ? 0.09f : 0.18f);
        float ndx = GyroMath.clamp(dx, -maxMove, maxMove);
        float ndy = GyroMath.clamp(dy, -maxMove, maxMove);

        if (Math.abs(ndx) < 1.5f && Math.abs(ndy) < 1.5f) return;

        float[] fit = GyroMath.fitStroke(startX, startY, ndx, ndy, screenW, screenH, 24f);
        startX = fit[0];
        startY = fit[1];
        float fitDx = fit[2] - startX;
        float fitDy = fit[3] - startY;
        float endX = fit[2];
        float endY = fit[3];

        Path path = new Path();
        path.moveTo(startX, startY);
        // For longer swipes, add intermediate points for a smoother curve
        float mag = Math.abs(fitDx) + Math.abs(fitDy);
        if (mag > 45f) {
            float midX = startX + fitDx * 0.5f;
            float midY = startY + fitDy * 0.5f;
            float bow = GyroMath.clamp(fitDy * 0.08f, -6f, 6f);
            path.quadTo(midX + bow, midY - bow, endX, endY);
        } else {
            path.lineTo(endX, endY);
        }

        long duration = Math.round((12 + (mag > 40 ? 4 : 0) + (mag > 100 ? 8 : 0))
                * durationScale * gestureDurationBoost);
        duration = Math.max(12, Math.min(160, duration));

        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, duration, false);
        GestureDescription.Builder builder = new GestureDescription.Builder();
        builder.addStroke(stroke);
        GestureDescription gesture = builder.build();

        gestureBusy = true;
        gestureStartMs = now;
        lastGestureMs = now;
        dispatchedCount++;
        logGesture(String.format("%02d:%02d:%02d  %+5.0f,%+5.0f  %dms",
                java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
                java.util.Calendar.getInstance().get(java.util.Calendar.MINUTE),
                java.util.Calendar.getInstance().get(java.util.Calendar.SECOND),
                fitDx, fitDy, duration));
        try {
            svc.dispatchGesture(gesture, new GestureResultCallback() {
                @Override
                public void onCompleted(GestureDescription gestureDescription) {
                    synchronized (GyroAimService.class) {
                        completedCount++;
                        cancelStreak = 0;
                        gestureDurationBoost = Math.max(1f, gestureDurationBoost - 0.15f);
                        gestureBusy = false;
                    }
                    flushSwipe();
                }
                @Override
                public void onCancelled(GestureDescription gestureDescription) {
                    boolean shift;
                    float[] next;
                    synchronized (GyroAimService.class) {
                        cancelledCount++;
                        gestureBusy = false;
                        long t = System.currentTimeMillis();
                        if (t - cancelStreakStartMs > 5000L) {
                            cancelStreak = 0;
                            cancelStreakStartMs = t;
                        }
                        cancelStreak++;
                        gestureDurationBoost = GyroMath.cancelDurationBoost(cancelStreak);
                        shift = cancelStreak >= 3;
                        next = shift ? SwipeZones.nextZone(swipeAreaX, swipeAreaY) : null;
                        if (shift) {
                            cancelStreak = 0;
                            swipeAreaX = next[0];
                            swipeAreaY = next[1];
                            logGesture("авто-сдвиг зоны -> " + String.format("%.2f,%.2f", next[0], next[1]));
                        }
                    }
                    if (shift) {
                        OverlayService.saveZone(next[0], next[1]);
                        android.widget.Toast.makeText(svc, String.format(
                                "Gyro Aim: зона свайпа сдвинута (%.2f / %.2f) — проверь камеру",
                                next[0], next[1]), android.widget.Toast.LENGTH_SHORT).show();
                    }
                }
            }, null);
        } catch (Exception e) {
            synchronized (GyroAimService.class) {
                gestureBusy = false;
            }
            logGesture("ошибка dispatch: " + e.getClass().getSimpleName());
        }
    }
}
