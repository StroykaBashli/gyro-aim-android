package com.gyroaim;

/**
 * Sensor-fusion math: converts device-frame gyroscope rates into
 * world-vertical yaw rate and display-horizontal pitch rate.
 * Pure Java so it can be unit-tested on the host.
 */
public final class GyroFusion {

    private GyroFusion() {}

    /**
     * World-frame vertical (Z) component of angular velocity.
     * R is the device->world rotation matrix from SensorManager.getRotationMatrixFromVector
     * (row-major 9 floats). w is gyro rate {wx, wy, wz} in rad/s (device frame).
     *
     * yawWorldZ = R[6]*wx + R[7]*wy + R[8]*wz
     * (third row of R dotted with w)
     */
    public static float worldYawRate(float[] R, float[] w) {
        if (R == null || R.length < 9 || w == null || w.length < 3) return 0f;
        return R[6] * w[0] + R[7] * w[1] + R[8] * w[2];
    }

    /**
     * Unit vector in DEVICE coordinates that points to the right edge of the display
     * for a given Android Surface rotation (0,1,2,3).
     * Matches SensorManager.remapCoordinateSystem conventions:
     *   0 -> AXIS_X, AXIS_Y
     *   1 -> AXIS_Y, AXIS_MINUS_X
     *   2 -> AXIS_MINUS_X, AXIS_MINUS_Y
     *   3 -> AXIS_MINUS_Y, AXIS_X
     */
    public static float[] displayRightVector(int displayRotation) {
        switch (displayRotation) {
            case 1: return new float[]{0f, 1f, 0f};
            case 2: return new float[]{-1f, 0f, 0f};
            case 3: return new float[]{0f, -1f, 0f};
            case 0:
            default: return new float[]{1f, 0f, 0f};
        }
    }

    /**
     * Pitch rate around the display-horizontal (screen-right) axis.
     * Positive = rotating the top of the screen toward the user / camera looks down.
     */
    public static float displayPitchRate(float[] w, int displayRotation) {
        if (w == null || w.length < 3) return 0f;
        float[] right = displayRightVector(displayRotation);
        return w[0] * right[0] + w[1] * right[1] + w[2] * right[2];
    }

    /**
     * Fallback mapping when no rotation vector is available: uses only display rotation
     * and assumes the phone is roughly upright (device Y or X is world vertical).
     * Returns {yawRate, pitchRate}.
     */
    public static float[] fallbackYawPitch(float[] w, int displayRotation) {
        if (w == null || w.length < 3) return new float[]{0f, 0f};
        float pitch = displayPitchRate(w, displayRotation);
        float yaw;
        switch (displayRotation) {
            case 1: yaw = -w[0]; break; // if screen-right is device +Y, world vertical ~ -device X
            case 3: yaw = w[0]; break;
            case 2: yaw = -w[1]; break;
            case 0:
            default: yaw = w[1]; break;
        }
        return new float[]{yaw, pitch};
    }
}
