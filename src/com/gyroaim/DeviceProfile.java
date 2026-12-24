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
     * HyperOS 2 Game Turbo aggressively kills processes with high-rate sensor wakeups.
     * SENSOR_DELAY_GAME (~50 Hz) is the balanced setting for Redmi Note 12:
     * enough for smooth 90 Hz camera motion without flooding the input pipeline.
     */
    public static int recommendedSensorRate(boolean xiaomi, float refreshHz) {
        return RATE_GAME;
    }

    /**
     * Minimum spacing between dispatched accessibility gestures.
     * Do not flood HyperOS with sub-frame strokes: 90 Hz -> 12 ms, 60 Hz -> 17 ms.
     */
    public static int recommendedGestureIntervalMs(float refreshHz) {
        float hz = refreshHz;
        if (!(hz >= 30f && hz <= 240f)) hz = 60f;
        return Math.max(12, Math.min(24, Math.round(1000f / hz)));
    }

    /** Balanced smoothing: fewer jittery strokes, less chance of gesture cancellation. */
    public static float recommendedSmoothing(boolean xiaomi, float refreshHz) {
        return 0.55f;
    }

    /** Default deadzone absorbs idle gyro bias without automatic calibration. */
    public static float recommendedDeadzone(boolean xiaomi, float refreshHz) {
        return 0.08f;
    }
}
