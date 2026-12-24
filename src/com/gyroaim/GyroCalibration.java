package com.gyroaim;

/**
 * Pure math for gyroscope bias calibration.
 * Collects stationary samples and computes a robust mean to subtract sensor drift.
 */
public final class GyroCalibration {

    private GyroCalibration() {}

    /**
     * Compute mean of samples, rejecting outliers farther than maxDeviation from
     * the median-of-three-ish robust center (mean after trimming min/max).
     * Returns float[]{biasX, biasY, biasZ} in rad/s; float[]{0,0,0} if empty.
     */
    public static float[] computeBias(float[][] samples, float maxDeviation) {
        if (samples == null || samples.length == 0) return new float[]{0f, 0f, 0f};

        float[] out = new float[3];
        for (int axis = 0; axis < 3; axis++) {
            float sum = 0f;
            int count = 0;
            float min = Float.POSITIVE_INFINITY;
            float max = Float.NEGATIVE_INFINITY;
            for (float[] s : samples) {
                if (s == null || s.length <= axis) continue;
                float v = s[axis];
                sum += v;
                count++;
                if (v < min) min = v;
                if (v > max) max = v;
            }
            if (count == 0) { out[axis] = 0f; continue; }
            float center = (sum - min - max) / Math.max(1, count - 2);
            // second pass: reject outliers relative to trimmed center
            float sum2 = 0f;
            int count2 = 0;
            for (float[] s : samples) {
                if (s == null || s.length <= axis) continue;
                float v = s[axis];
                if (Math.abs(v - center) <= maxDeviation) {
                    sum2 += v;
                    count2++;
                }
            }
            out[axis] = count2 > 0 ? sum2 / count2 : center;
        }
        return out;
    }

    /** Subtract bias from a 3-axis gyro sample in-place-safe (returns new array). */
    public static float[] subtractBias(float[] sample, float[] bias) {
        float[] out = new float[sample.length];
        for (int i = 0; i < sample.length; i++) {
            out[i] = sample[i] - (bias != null && i < bias.length ? bias[i] : 0f);
        }
        return out;
    }

    /** True when all three gyro axes are within the stationary threshold (rad/s). */
    public static boolean isStationary(float[] sample, float maxRateRadPerSec) {
        if (sample == null || sample.length < 3) return false;
        return Math.max(Math.abs(sample[0]),
                Math.max(Math.abs(sample[1]), Math.abs(sample[2]))) <= maxRateRadPerSec;
    }

    /**
     * True only if the collected samples represent a still device:
     * at least minSamples readings and peak-to-peak spread on every axis
     * within maxSpread (rad/s). Prevents overwriting a good bias with
     * garbage when the player moved the phone during calibration.
     */
    public static boolean isStableWindow(float[][] samples, int minSamples, float maxSpread) {
        if (samples == null || samples.length < minSamples || minSamples < 1) return false;
        for (int axis = 0; axis < 3; axis++) {
            float min = Float.POSITIVE_INFINITY;
            float max = Float.NEGATIVE_INFINITY;
            int count = 0;
            for (float[] s : samples) {
                if (s == null || s.length <= axis) continue;
                min = Math.min(min, s[axis]);
                max = Math.max(max, s[axis]);
                count++;
            }
            if (count < minSamples || (max - min) > maxSpread) return false;
        }
        return true;
    }

    /** Blend a slowly-updated stationary bias estimate into the current bias. */
    public static float[] trackBias(float[] currentBias, float[] measuredBias, float alpha) {
        if (currentBias == null || measuredBias == null || currentBias.length < 3
                || measuredBias.length < 3) return currentBias;
        float a = clamp(alpha, 0f, 1f);
        return new float[]{
                currentBias[0] + a * (measuredBias[0] - currentBias[0]),
                currentBias[1] + a * (measuredBias[1] - currentBias[1]),
                currentBias[2] + a * (measuredBias[2] - currentBias[2])
        };
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Clamp stored bias so a bad calibration cannot break control. */
    public static float[] clampBias(float[] bias, float maxAbs) {
        float[] out = new float[3];
        if (bias == null) return out;
        for (int i = 0; i < 3 && i < bias.length; i++) {
            out[i] = GyroMath.clamp(bias[i], -maxAbs, maxAbs);
        }
        return out;
    }
}
