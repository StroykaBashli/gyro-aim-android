package com.gyroaim;

import java.util.Locale;

/**
 * Device-specific tuning (pure Java, host-testable).
 * Target: Redmi Note 12 (90 Hz AMOLED, Snapdragon 685) on HyperOS 2.
 * HyperOS aggressively freezes background services and adds latency to
 * touch gestures unless the app is whitelisted and sampling matches the panel.
 */
public final class DeviceProfile {

    public static final int RATE_ECONOMY = 0;
    public static final int RATE_GAME = 1;
    public static final int RATE_MAX = 2;

    private DeviceProfile() {}

    /** Xiaomi / Redmi / POCO all share HyperOS 2 background policies. */
    public static boolean isXiaomi(String manufacturer) {
        if (manufacturer == null) return false;
        String m = manufacturer.toLowerCase(Locale.ROOT);
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco");
    }

    /** HyperOS 2 exposes ro.mi.os.version.* (e.g. OS2.0.x) or OS2 in Build.DISPLAY. */
    public static boolean isHyperOs2(String osVersion, String display) {
        String a = (osVersion == null ? "" : osVersion).toLowerCase(Locale.ROOT);
        String b = (display == null ? "" : display).toLowerCase(Locale.ROOT);
        return a.contains("os2") || b.contains("os2") || b.contains("hyperos 2");
    }

    /**
     * Sensor sampling: Redmi Note 12's gyro comfortably delivers 100-200 Hz.
     * On a 90 Hz panel, SENSOR_DELAY_FASTEST keeps per-frame tilt delta small
     * and cancels out quantization of swipe steps.
     */
    public static int recommendedSensorRate(boolean xiaomi, float refreshHz) {
        if (xiaomi || refreshHz >= 85f) return RATE_MAX;
        return RATE_GAME;
    }

    /**
     * Minimum spacing between dispatched accessibility gestures.
     * Aligning to the display frame avoids queued/cancelled strokes on HyperOS:
     * 90 Hz -> 9 ms, 60 Hz -> 15 ms, 120 Hz -> 8 ms (clamped to 8 ms).
     */
    public static int recommendedGestureIntervalMs(float refreshHz) {
        float hz = refreshHz;
        if (!(hz >= 30f && hz <= 240f)) hz = 60f;
        return Math.max(8, Math.min(20, Math.round(1000f / hz) - 2));
    }

    /** Lower latency on 90 Hz panels; heavier smoothing only on 60 Hz screens. */
    public static float recommendedSmoothing(boolean xiaomi, float refreshHz) {
        return (xiaomi || refreshHz >= 85f) ? 0.45f : 0.55f;
    }

    /** Smaller deadzone with high-rate gyro removes the "sticky start" feeling. */
    public static float recommendedDeadzone(boolean xiaomi, float refreshHz) {
        return (xiaomi || refreshHz >= 85f) ? 0.07f : 0.08f;
    }
}
