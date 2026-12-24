package com.gyroaim;

/**
 * Candidate touch zones for the camera swipe. Different Minecraft builds
 * (official, modded, pirate, Pojav) place joystick/buttons differently, so if
 * dispatched gestures are repeatedly cancelled we cycle to another safe zone.
 */
public final class SwipeZones {

    public static final float[][] CANDIDATES = {
            {0.68f, 0.48f}, // default: right-middle (typical camera area in landscape)
            {0.50f, 0.50f}, // center
            {0.32f, 0.48f}, // left-middle
            {0.72f, 0.62f}, // right-lower
            {0.50f, 0.32f}, // center-upper
    };

    private SwipeZones() {}

    public static int nearestIndex(float x, float y) {
        int best = 0;
        float bestDist = Float.POSITIVE_INFINITY;
        for (int i = 0; i < CANDIDATES.length; i++) {
            float dx = CANDIDATES[i][0] - x;
            float dy = CANDIDATES[i][1] - y;
            float d = dx * dx + dy * dy;
            if (d < bestDist) { bestDist = d; best = i; }
        }
        return best;
    }

    /** Return the next candidate zone after the one closest to (x, y). */
    public static float[] nextZone(float x, float y) {
        int idx = nearestIndex(x, y);
        return CANDIDATES[(idx + 1) % CANDIDATES.length];
    }
}
