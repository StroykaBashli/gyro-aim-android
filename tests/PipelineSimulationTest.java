import com.gyroaim.GyroCalibration;
import com.gyroaim.GyroFusion;
import com.gyroaim.GyroMath;

/**
 * End-to-end pure-Java simulation of the tilt -> swipe pipeline.
 * Verifies physics and default direction conventions for portrait and landscape
 * without needing a physical Android device.
 */
public class PipelineSimulationTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void ok(boolean cond, String name) {
        if (cond) { passed++; }
        else { failed++; System.out.println("FAIL: " + name); }
    }

    private static void eq(float got, float want, float eps, String name) {
        ok(Math.abs(got - want) <= eps, name + " (got " + got + ", want " + want + ")");
    }

    /** Matrix product of two 3x3 row-major matrices. */
    private static float[] mul(float[] a, float[] b) {
        float[] out = new float[9];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++)
                out[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
        return out;
    }

    private static float[] transpose(float[] a) {
        return new float[]{a[0], a[3], a[6], a[1], a[4], a[7], a[2], a[5], a[8]};
    }

    private static float[] matVec(float[] a, float[] v) {
        return new float[]{
                a[0] * v[0] + a[1] * v[1] + a[2] * v[2],
                a[3] * v[0] + a[4] * v[1] + a[5] * v[2],
                a[6] * v[0] + a[7] * v[1] + a[8] * v[2]
        };
    }

    /** Rotation around world axis X/Y/Z by radians (world = east, north, up). */
    private static float[] rot(char axis, float rad) {
        float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
        if (axis == 'X') return new float[]{1, 0, 0, 0, c, -s, 0, s, c};
        if (axis == 'Y') return new float[]{c, 0, s, 0, 1, 0, -s, 0, c};
        return new float[]{c, -s, 0, s, c, 0, 0, 0, 1};
    }

    /** Device->world orientation matrix M (columns = device axes in world coords). */
    private static float[] portraitUpright() {
        // screen right = east, screen up = world up, screen normal = south (toward user)
        return new float[]{1, 0, 0, 0, 0, -1, 0, 1, 0};
    }

    private static float[] landscapeRotation1() {
        // Surface.ROTATION_1: display right = +device Y = east, top = -device X = up
        return new float[]{0, 1, 0, 0, 0, -1, -1, 0, 0};
    }

    /** M has device axes as columns, which is exactly Android's device->world R. */
    private static float[] androidR(float[] M) {
        return M;
    }

    /** Since v_world = R * v_device, angular rates satisfy w_device = R^T * w_world. */
    private static float[] toDeviceGyro(float[] R, float[] worldRate) {
        return matVec(transpose(R), worldRate);
    }

    public static void main(String[] args) {
        // 1. Portrait upright: turning phone RIGHT (yaw right = negative world-up rate)
        //    must produce a LEFT swipe (drag-world convention = camera turns right).
        float[] R0 = androidR(portraitUpright());
        float[] wRight = toDeviceGyro(R0, new float[]{0f, 0f, -1f});
        float yaw0 = GyroFusion.worldYawRate(R0, wRight);
        eq(yaw0, -1f, 0.001f, "portrait yaw right is negative world-up rate");
        float[] swipe0 = GyroMath.ratesToSwipe(yaw0, 0f, 0.05f, 1f, 14f, false, true);
        ok(swipe0[0] < -1f, "portrait yaw right -> swipe left (camera right)");

        // 2. Landscape (ROTATION_1), any roll/yaw tilt of the phone:
        //    world-vertical yaw stays exact even when the phone is tilted 30 degrees.
        float[] M1 = mul(rot('Z', 0.7f), mul(rot('X', 0.52f), landscapeRotation1()));
        float[] R1 = androidR(M1);
        float[] wYaw = toDeviceGyro(R1, new float[]{0f, 0f, -1.2f});
        eq(GyroFusion.worldYawRate(R1, wYaw), -1.2f, 0.001f,
                "world yaw invariant under tilt/roll in landscape");
        float[] swYaw = GyroMath.ratesToSwipe(GyroFusion.worldYawRate(R1, wYaw), 0f,
                0.05f, 1f, 14f, false, true);
        ok(swYaw[0] < -1f, "landscape yaw right -> swipe left");

        // 3. Landscape pitch DOWN (rotation about display-right axis) -> swipe UP (dy < 0).
        float[] rightDevice = GyroFusion.displayRightVector(1);
        float[] rightWorld = matVec(M1, rightDevice);
        float[] wPitchDown = toDeviceGyro(R1, new float[]{
                rightWorld[0] * 0.9f, rightWorld[1] * 0.9f, rightWorld[2] * 0.9f});
        float pitch1 = GyroFusion.displayPitchRate(wPitchDown, 1);
        eq(pitch1, 0.9f, 0.001f, "landscape pitch-down rate positive about display-right");
        float[] swPitch = GyroMath.ratesToSwipe(0f, pitch1, 0.05f, 1f, 14f, false, true);
        ok(swPitch[1] < -1f, "pitch down -> swipe up (Minecraft look down)");

        // 4. Stationary gyro with constant residual bias: after bias subtraction,
        //    deadzone filters out drift completely.
        float[] biased = new float[]{0.02f, -0.015f, 0.01f};
        float[] corrected = GyroCalibration.subtractBias(biased, new float[]{0.02f, -0.015f, 0.01f});
        eq(GyroFusion.worldYawRate(R1, corrected), 0f, 0.0001f, "bias fully removed");
        eq(GyroMath.applyDeadzone(GyroFusion.displayPitchRate(corrected, 1), 0.08f),
                0f, 0.0001f, "deadzone suppresses residual noise");

        // 5. Single-frame glitch cannot create a large sudden swipe, while
        //    a sustained turn ramps up to full speed within 3 frames.
        float prevY = 0f;
        for (int i = 0; i < 4; i++) {
            float[] g = GyroMath.limitRateStep(8f, 0f, prevY, 0f, 3.5f);
            prevY = g[0];
        }
        eq(prevY, 8f, 0.001f, "sustained turn reaches target rate");
        float[] gGlitch = GyroMath.limitRateStep(-25f, 25f, 0f, 0f, 3.5f);
        ok(Math.abs(gGlitch[0]) <= 3.5f && Math.abs(gGlitch[1]) <= 3.5f,
                "sensor spike limited to 3.5 rad/s per frame");

        // 6. Smoothing converges toward steady input and decays back to zero.
        float sm = 0f;
        for (int i = 0; i < 30; i++) sm = GyroMath.smooth(sm, 20f, 0.55f);
        ok(sm > 19.9f, "smoothing converges to steady swipe");
        for (int i = 0; i < 30; i++) sm = GyroMath.smooth(sm, 0f, 0.30f);
        ok(sm < 0.01f, "smoothing returns to zero when phone stops");

        System.out.println("Pipeline simulation: Passed " + passed + " Failed " + failed);
        if (failed > 0) System.exit(1);
    }
}
