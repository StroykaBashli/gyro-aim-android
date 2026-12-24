package com.gyroaim;

/**
 * Pure math helpers for gyro aim. No Android dependencies so it can be unit-tested on the host.
 */
public final class GyroMath {

    private GyroMath() {}

    public static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    public static float applyDeadzone(float v, float deadzone) {
        if (Math.abs(v) < deadzone) return 0f;
        // smooth ramp after deadzone to avoid jump
        float sign = v > 0 ? 1f : -1f;
        return sign * (Math.abs(v) - deadzone);
    }

    /**
     * Map gyro rotation rates (rad/s) to screen swipe pixels.
     *
     * @param yawRateRadPerSec   rotation rate around the axis that corresponds to "turn left/right" (rad/s)
     * @param pitchRateRadPerSec rotation rate around the axis that corresponds to "tilt up/down" (rad/s)
     * @param dtSeconds          delta time in seconds
     * @param sensitivity        user sensitivity multiplier
     * @param pxPerDegreeBase    base pixels per degree of phone rotation
     * @param invertX            invert horizontal
     * @param invertY            invert vertical
     * @return float[]{dx, dy} pixels to swipe
     */
    public static float[] ratesToSwipe(float yawRateRadPerSec, float pitchRateRadPerSec,
                                       float dtSeconds, float sensitivity,
                                       float pxPerDegreeBase,
                                       boolean invertX, boolean invertY) {
        float yawDeg = (float) Math.toDegrees(yawRateRadPerSec) * dtSeconds;
        float pitchDeg = (float) Math.toDegrees(pitchRateRadPerSec) * dtSeconds;

        float dx = yawDeg * pxPerDegreeBase * sensitivity;
        float dy = pitchDeg * pxPerDegreeBase * sensitivity;

        if (invertX) dx = -dx;
        if (invertY) dy = -dy;

        return new float[]{dx, dy};
    }

    /**
     * Apply smoothing (exponential moving average) to a value.
     * alpha=1 means no smoothing (use new value), alpha close to 0 means very smooth/slow.
     */
    public static float smooth(float previous, float current, float alpha) {
        return previous + alpha * (current - previous);
    }

    /**
     * Map sensor axes to screen yaw/pitch rates based on display rotation.
     *
     * Sensor coordinate system (phone): x = right, y = up, z = out of screen.
     * Gyroscope reports rotation rate around these axes (rad/s).
     * - values[0] = rate around X (pitching the phone top toward/away from you)
     * - values[1] = rate around Y (rolling)
     * - values[2] = rate around Z (yawing the phone flat on table / turning left-right when upright)
     *
     * For a phone held in landscape (which is how MC is usually played) we need to remap.
     *
     * @param sensorX gyro values[0]
     * @param sensorY gyro values[1]
     * @param sensorZ gyro values[2]
     * @param displayRotation Surface.ROTATION_0/90/180/270 as int 0-3
     * @return float[]{yawRate, pitchRate} in rad/s where yawRate>0 means "turn right", pitchRate>0 means "look down"
     */
    public static float[] mapGyroToYawPitch(float sensorX, float sensorY, float sensorZ, int displayRotation) {
        float yawRate;
        float pitchRate;
        switch (displayRotation) {
            case 1: // ROTATION_90 (landscape, usual)
                // Phone rotated 90deg counterclockwise from natural portrait to landscape.
                // In this orientation: turning the phone left/right is rotation around sensor Y.
                // Tilting top/bottom toward you is rotation around sensor X.
                yawRate = -sensorY;
                pitchRate = sensorX;
                break;
            case 3: // ROTATION_270 (landscape reversed)
                yawRate = sensorY;
                pitchRate = -sensorX;
                break;
            case 2: // ROTATION_180 (portrait upside down)
                yawRate = sensorZ;
                pitchRate = -sensorX;
                break;
            case 0: // ROTATION_0 (portrait)
            default:
                // Upright portrait: turning left/right is around Z axis, tilt up/down around X.
                yawRate = -sensorZ;
                pitchRate = -sensorX;
                break;
        }
        return new float[]{yawRate, pitchRate};
    }


    /**
     * Non-linear gain for gyro aim: precise on slow tilts, fast on quick turns.
     * gain(rate) = precision + (boost - precision) * (1 - exp(-rate / knee))
     *
     * @param absRateDegPerSec absolute angular rate in degrees/second
     * @param precision        gain at very slow movement (e.g. 0.7)
     * @param boost            max gain at fast turns (e.g. 1.5)
     * @param kneeDegPerSec    rate at which gain reaches ~63% of the boost range
     */
    public static float nonlinearGain(float absRateDegPerSec, float precision, float boost, float kneeDegPerSec) {
        if (kneeDegPerSec <= 0f) return 1f;
        float t = (float) (1.0 - Math.exp(-Math.max(0f, absRateDegPerSec) / kneeDegPerSec));
        return precision + (boost - precision) * t;
    }

    /**
     * Sanitize sensor timestamp delta (in nanoseconds) into seconds for integration.
     * Keeps real elapsed time up to 60 ms so rotation is not lost on a slow frame,
     * but replaces implausible gaps (suspend/resume, first sample) with a 16 ms default.
     */
    public static float sanitizeDt(long deltaNs) {
        if (deltaNs <= 0L) return 0.016f;
        float dt = deltaNs / 1_000_000_000f;
        if (dt > 0.06f) return 0.016f;
        return Math.max(0.001f, dt);
    }

    /** Axis modes for games that only accept horizontal (or only vertical) camera swipes. */
    public static final int AXIS_BOTH = 0;
    public static final int AXIS_YAW_ONLY = 1;
    public static final int AXIS_PITCH_ONLY = 2;

    /** Zero out disabled axes before dispatching a gesture. */
    public static float[] selectAxes(float dx, float dy, int axisMode) {
        switch (axisMode) {
            case AXIS_YAW_ONLY: return new float[]{dx, 0f};
            case AXIS_PITCH_ONLY: return new float[]{0f, dy};
            case AXIS_BOTH:
            default: return new float[]{dx, dy};
        }
    }

    /**
     * Reject single-frame sensor spikes while still allowing fast sustained turns.
     * Limits the change of each rate relative to the previous frame to maxDelta (rad/s).
     * At 60 Hz a default of 3.5 rad/s lets a full-speed 10 rad/s flick develop in ~3 frames
     * but clamps implausible 30+ rad/s glitches.
     */
    public static float[] limitRateStep(float yaw, float pitch,
                                        float prevYaw, float prevPitch, float maxDelta) {
        if (maxDelta <= 0f) return new float[]{yaw, pitch};
        return new float[]{
                clamp(yaw, prevYaw - maxDelta, prevYaw + maxDelta),
                clamp(pitch, prevPitch - maxDelta, prevPitch + maxDelta)
        };
    }

    /**
     * Fit a swipe stroke inside the screen while preserving the exact requested displacement
     * whenever possible. Returns {startX, startY, endX, endY}.
     * If the displacement itself is larger than the available area, it is scaled down
     * proportionally so neither endpoint ever leaves the safe margin.
     */
    public static float[] fitStroke(float startX, float startY, float dx, float dy,
                                    float screenW, float screenH, float margin) {
        float m = Math.min(margin, Math.min(screenW, screenH) * 0.25f);
        float minX = m;
        float maxX = screenW - m;
        float minY = m;
        float maxY = screenH - m;

        // Scale down if a single axis cannot fit even at the opposite edge.
        float scale = 1f;
        if (Math.abs(dx) > maxX - minX) scale = Math.min(scale, (maxX - minX) / Math.abs(dx));
        if (Math.abs(dy) > maxY - minY) scale = Math.min(scale, (maxY - minY) / Math.abs(dy));
        dx *= scale;
        dy *= scale;

        float sx = clamp(startX, minX, maxX);
        float sy = clamp(startY, minY, maxY);
        float ex = sx + dx;
        float ey = sy + dy;

        if (ex < minX) { float shift = minX - ex; sx += shift; ex += shift; }
        if (ex > maxX) { float shift = ex - maxX; sx -= shift; ex -= shift; }
        if (ey < minY) { float shift = minY - ey; sy += shift; ey += shift; }
        if (ey > maxY) { float shift = ey - maxY; sy -= shift; ey -= shift; }

        sx = clamp(sx, minX, maxX);
        sy = clamp(sy, minY, maxY);
        ex = clamp(ex, minX, maxX);
        ey = clamp(ey, minY, maxY);
        return new float[]{sx, sy, ex, ey};
    }

    /**
     * Duration multiplier applied after cancelled gestures: some Minecraft builds
     * ignore ultra-fast (<16 ms) touch drags. Slowing the stroke slightly on
     * repeated cancellations makes camera motion register reliably.
     */
    public static float cancelDurationBoost(int cancelStreak) {
        if (cancelStreak <= 0) return 1f;
        return clamp(1f + 0.25f * cancelStreak, 1f, 1.75f);
    }

    /**
     * Compute delta angle handling wrap-around at +/-180 degrees.
     */
    public static float angleDelta(float current, float previous) {
        float d = current - previous;
        if (d > 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }
}
