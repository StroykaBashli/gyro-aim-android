import com.gyroaim.GyroMath;
import com.gyroaim.GyroCalibration;
import com.gyroaim.GyroFusion;
import com.gyroaim.TargetMatcher;
import com.gyroaim.SwipeZones;
import com.gyroaim.DeviceProfile;

public class GyroMathTest {
    static int passed = 0;
    static int failed = 0;

    static void ok(boolean cond, String name) {
        if (cond) { passed++; System.out.println("PASS: " + name); }
        else { failed++; System.out.println("FAIL: " + name); }
    }

    static void eq(float a, float b, float eps, String name) {
        ok(Math.abs(a - b) <= eps, name + " (got " + a + " expected " + b + ")");
    }

    public static void main(String[] args) {
        // clamp
        eq(GyroMath.clamp(5, 0, 10), 5, 0.001f, "clamp inside");
        eq(GyroMath.clamp(-5, 0, 10), 0, 0.001f, "clamp low");
        eq(GyroMath.clamp(15, 0, 10), 10, 0.001f, "clamp high");

        // deadzone
        eq(GyroMath.applyDeadzone(0.05f, 0.1f), 0f, 0.001f, "deadzone inside");
        eq(GyroMath.applyDeadzone(-0.05f, 0.1f), 0f, 0.001f, "deadzone inside neg");
        eq(GyroMath.applyDeadzone(0.3f, 0.1f), 0.2f, 0.001f, "deadzone above");
        eq(GyroMath.applyDeadzone(-0.3f, 0.1f), -0.2f, 0.001f, "deadzone below neg");

        // angleDelta wrap
        eq(GyroMath.angleDelta(179f, -179f), -2f, 0.001f, "angle wrap positive");
        eq(GyroMath.angleDelta(-179f, 179f), 2f, 0.001f, "angle wrap negative");
        eq(GyroMath.angleDelta(10f, 5f), 5f, 0.001f, "angle normal");

        // ratesToSwipe basic
        float[] s = GyroMath.ratesToSwipe((float)Math.toRadians(90), 0f, 1.0f, 1.0f, 10f, false, false);
        // 90 deg/s * 1s * 10 px/deg = 900
        eq(s[0], 900f, 1.0f, "ratesToSwipe yaw");
        eq(s[1], 0f, 0.001f, "ratesToSwipe pitch zero");

        float[] s2 = GyroMath.ratesToSwipe((float)Math.toRadians(10), (float)Math.toRadians(-5), 0.1f, 2.0f, 10f, false, false);
        // yaw: 10 deg * 0.1? wait: toDegrees(rate)*dt gives degrees moved = 10*0.1 = 1 deg; *10*2 = 20
        eq(s2[0], 20f, 0.5f, "ratesToSwipe scaled yaw");
        eq(s2[1], -10f, 0.5f, "ratesToSwipe scaled pitch");

        float[] s3 = GyroMath.ratesToSwipe((float)Math.toRadians(10), (float)Math.toRadians(5), 0.1f, 1.0f, 10f, true, true);
        eq(s3[0], -10f, 0.5f, "ratesToSwipe invertX");
        eq(s3[1], -5f, 0.5f, "ratesToSwipe invertY");

        // mapGyroToYawPitch
        // ROTATION_0 (portrait): yawRate = -sensorZ, pitchRate = -sensorX
        float[] m0 = GyroMath.mapGyroToYawPitch(1f, 2f, 3f, 0);
        eq(m0[0], -3f, 0.001f, "map rot0 yaw from Z");
        eq(m0[1], -1f, 0.001f, "map rot0 pitch from X");

        // ROTATION_90 (landscape): yawRate = -sensorY, pitchRate = sensorX
        float[] m1 = GyroMath.mapGyroToYawPitch(1f, 2f, 3f, 1);
        eq(m1[0], -2f, 0.001f, "map rot90 yaw from -Y");
        eq(m1[1], 1f, 0.001f, "map rot90 pitch from X");

        // ROTATION_270
        float[] m3 = GyroMath.mapGyroToYawPitch(1f, 2f, 3f, 3);
        eq(m3[0], 2f, 0.001f, "map rot270 yaw from Y");
        eq(m3[1], -1f, 0.001f, "map rot270 pitch from -X");

        // smooth
        eq(GyroMath.smooth(0f, 10f, 1f), 10f, 0.001f, "smooth alpha1");
        eq(GyroMath.smooth(0f, 10f, 0f), 0f, 0.001f, "smooth alpha0");
        eq(GyroMath.smooth(0f, 10f, 0.5f), 5f, 0.001f, "smooth alpha0.5");


        // extra: deadzone preserves sign
        eq(GyroMath.applyDeadzone(0.1f, 0.1f), 0f, 0.001f, "deadzone boundary");
        eq(GyroMath.applyDeadzone(0.11f, 0.1f), 0.01f, 0.001f, "deadzone just above");

        // ROTATION_180
        float[] m2 = GyroMath.mapGyroToYawPitch(1f, 2f, 3f, 2);
        eq(m2[0], 3f, 0.001f, "map rot180 yaw from Z");
        eq(m2[1], -1f, 0.001f, "map rot180 pitch from -X");

        // angleDelta zero
        eq(GyroMath.angleDelta(30f, 30f), 0f, 0.001f, "angle delta zero");

        // GyroCalibration
        float[][] stationary = {
            {0.01f, -0.02f, 0.03f},
            {0.02f, -0.01f, 0.02f},
            {0.01f, -0.02f, 0.03f},
            {0.02f, -0.01f, 0.02f},
            {2.5f, -3.0f, 1.0f} // outlier from bump
        };
        float[] bias = GyroCalibration.computeBias(stationary, 0.2f);
        eq(bias[0], 0.015f, 0.002f, "calibration bias X ignores outlier");
        eq(bias[1], -0.015f, 0.002f, "calibration bias Y ignores outlier");
        eq(bias[2], 0.025f, 0.002f, "calibration bias Z ignores outlier");

        float[] corrected = GyroCalibration.subtractBias(new float[]{0.515f, -0.515f, 1.025f}, bias);
        eq(corrected[0], 0.5f, 0.003f, "subtractBias X");
        eq(corrected[1], -0.5f, 0.003f, "subtractBias Y");
        eq(corrected[2], 1.0f, 0.003f, "subtractBias Z");

        float[] clamped = GyroCalibration.clampBias(new float[]{5f, -5f, 0.1f}, 0.5f);
        eq(clamped[0], 0.5f, 0.001f, "clampBias high");
        eq(clamped[1], -0.5f, 0.001f, "clampBias low");
        eq(clamped[2], 0.1f, 0.001f, "clampBias inside");

        float[] emptyBias = GyroCalibration.computeBias(new float[][]{}, 0.2f);
        eq(emptyBias[0], 0f, 0.001f, "computeBias empty");

        // Simulated pipeline: 30 deg/s yaw in landscape for 1.0s at 1.0x -> 30 deg * 14 px/deg = 420 px
        float[] inp = GyroMath.mapGyroToYawPitch(0f, -(float)Math.toRadians(30), 0f, 1);
        float[] sw = GyroMath.ratesToSwipe(inp[0], inp[1], 1.0f, 1.0f, 14f, false, false);
        eq(sw[0], 420f, 1.0f, "pipeline landscape yaw 30deg -> 420px");

        // GyroFusion: identity rotation (device == world, Z up), w = (0,0,1) => yaw 1
        float[] idR = {1,0,0, 0,1,0, 0,0,1};
        eq(GyroFusion.worldYawRate(idR, new float[]{0f, 0f, 1f}), 1f, 0.001f, "fusion yaw identity Z");
        eq(GyroFusion.worldYawRate(idR, new float[]{1f, 0f, 0f}), 0f, 0.001f, "fusion yaw identity X zero");

        // device Y mapped to world Z (upright portrait): R col1 = (0,0,1)
        float[] uprightR = {1,0,0, 0,0,1, 0,-1,0}; // rows: (1,0,0),(0,0,1),(0,-1,0)
        // With uprightR, row2 = (0,-1,0) so worldZ = -wy
        eq(GyroFusion.worldYawRate(uprightR, new float[]{0f, 2f, 0f}), -2f, 0.001f, "fusion upright row2");

        // displayRightVector for all rotations
        float[] r0 = GyroFusion.displayRightVector(0);
        eq(r0[0], 1f, 0.001f, "display right rot0 X");
        float[] r1 = GyroFusion.displayRightVector(1);
        eq(r1[1], 1f, 0.001f, "display right rot1 Y");
        float[] r2 = GyroFusion.displayRightVector(2);
        eq(r2[0], -1f, 0.001f, "display right rot2 -X");
        float[] r3 = GyroFusion.displayRightVector(3);
        eq(r3[1], -1f, 0.001f, "display right rot3 -Y");

        // displayPitchRate
        eq(GyroFusion.displayPitchRate(new float[]{0.5f, 0f, 0f}, 0), 0.5f, 0.001f, "pitch rot0 wx");
        eq(GyroFusion.displayPitchRate(new float[]{0f, 0.5f, 0f}, 1), 0.5f, 0.001f, "pitch rot1 wy");
        eq(GyroFusion.displayPitchRate(new float[]{-0.5f, 0f, 0f}, 2), 0.5f, 0.001f, "pitch rot2 -wx");
        eq(GyroFusion.displayPitchRate(new float[]{0f, -0.5f, 0f}, 3), 0.5f, 0.001f, "pitch rot3 -wy");

        // fallbackYawPitch upright portrait
        float[] fb0 = GyroFusion.fallbackYawPitch(new float[]{0.3f, 0.7f, 0f}, 0);
        eq(fb0[0], 0.7f, 0.001f, "fallback rot0 yaw wy");
        eq(fb0[1], 0.3f, 0.001f, "fallback rot0 pitch wx");

        // Nonlinear gain
        float g0 = GyroMath.nonlinearGain(0f, 0.7f, 1.6f, 60f);
        eq(g0, 0.7f, 0.001f, "nonlinear gain at zero rate = precision");
        float gk = GyroMath.nonlinearGain(60f, 0.7f, 1.6f, 60f);
        eq(gk, 0.7f + 0.9f*0.6321f, 0.01f, "nonlinear gain at knee");
        float gHi = GyroMath.nonlinearGain(600f, 0.7f, 1.6f, 60f);
        ok(gHi > 1.55f && gHi <= 1.601f, "nonlinear gain saturates at boost (" + gHi + ")");
        ok(GyroMath.nonlinearGain(5f, 0.7f, 1.6f, 60f) < GyroMath.nonlinearGain(120f, 0.7f, 1.6f, 60f),
                "nonlinear gain monotonic");
        eq(GyroMath.nonlinearGain(30f, 0.7f, 1.6f, 0f), 1f, 0.001f, "nonlinear gain invalid knee -> 1");

        // sanitizeDt
        eq(GyroMath.sanitizeDt(0L), 0.016f, 0.0001f, "sanitizeDt zero -> default 16ms");
        eq(GyroMath.sanitizeDt(-1000L), 0.016f, 0.0001f, "sanitizeDt negative -> default 16ms");
        eq(GyroMath.sanitizeDt(20_000_000L), 0.020f, 0.0001f, "sanitizeDt preserves 20ms");
        eq(GyroMath.sanitizeDt(50_000_000L), 0.050f, 0.0001f, "sanitizeDt preserves 50ms");
        eq(GyroMath.sanitizeDt(2_000_000_000L), 0.016f, 0.0001f, "sanitizeDt caps >60ms gap");
        eq(GyroMath.sanitizeDt(100_000L), 0.001f, 0.0001f, "sanitizeDt minimum 1ms");
        // Slow frame must not lose rotation: 50 ms at 60 deg/s = 3 deg => 42 px
        float[] slowSwipe = GyroMath.ratesToSwipe((float) Math.toRadians(60), 0f,
                GyroMath.sanitizeDt(50_000_000L), 1f, 14f, false, false);
        eq(slowSwipe[0], 42f, 0.5f, "slow 50ms frame preserves rotation");

        // TargetMatcher: official, pirate/repackaged, PojavLauncher
        ok(TargetMatcher.isGamePackage("com.mojang.minecraftpe", ""), "official package matches");
        ok(TargetMatcher.isGamePackage("com.mojang.minecraftpe.mod", ""), "repackaged official matches");
        ok(TargetMatcher.isGamePackage("ru.mc.piratecraft", ""), "pirate craft package matches");
        ok(TargetMatcher.isGamePackage("net.kdt.pojavlaunch", ""), "pojavlauncher matches");
        ok(TargetMatcher.isGamePackage("com.example.bedrockmod", ""), "bedrock mod matches");
        ok(!TargetMatcher.isGamePackage("com.android.settings", ""), "settings not matched");
        ok(!TargetMatcher.isGamePackage("com.mojang.minecraftpe", "net.kdt.pojavlaunch"),
                "explicit target overrides heuristic");
        ok(TargetMatcher.shouldDispatch(false, "com.android.settings", "com.mojang.minecraftpe", ""),
                "unrestricted mode dispatches anywhere");
        ok(!TargetMatcher.shouldDispatch(true, "com.android.settings", "", ""),
                "restricted mode blocks unrelated app");
        ok(TargetMatcher.shouldDispatch(true, "com.mojang.minecraftpe", "", ""),
                "restricted mode allows MC");

        // Auto-detected candidates and label matching
        ok(TargetMatcher.containsToken("com.xyz.game,net.kdt.pojavlaunch", "com.xyz.game"),
                "candidate CSV exact match");
        ok(!TargetMatcher.containsToken("com.xyz.game,net.kdt.pojavlaunch", "com.xyz.game2"),
                "candidate CSV not substring");
        ok(TargetMatcher.shouldDispatch(true, "com.xyz.game", "", "com.xyz.game"),
                "candidate package accepted even without keywords");
        ok(TargetMatcher.looksLikeMinecraft("Minecraft PE", "com.xyz.game"),
                "label detection Minecraft");
        ok(TargetMatcher.looksLikeMinecraft("Майнкрафт", "com.abc.app"),
                "label detection Russian");
        ok(TargetMatcher.looksLikeMinecraft("Game", "net.kdt.pojavlaunch"),
                "package detection Pojav");
        ok(!TargetMatcher.looksLikeMinecraft("Калькулятор", "com.android.calculator2"),
                "unrelated app not detected");

        // Axis modes
        float[] ab = GyroMath.selectAxes(12f, -7f, GyroMath.AXIS_BOTH);
        eq(ab[0], 12f, 0.001f, "axis both dx");
        eq(ab[1], -7f, 0.001f, "axis both dy");
        float[] ay = GyroMath.selectAxes(12f, -7f, GyroMath.AXIS_YAW_ONLY);
        eq(ay[0], 12f, 0.001f, "axis yaw-only dx");
        eq(ay[1], 0f, 0.001f, "axis yaw-only dy zero");
        float[] ap = GyroMath.selectAxes(12f, -7f, GyroMath.AXIS_PITCH_ONLY);
        eq(ap[0], 0f, 0.001f, "axis pitch-only dx zero");
        eq(ap[1], -7f, 0.001f, "axis pitch-only dy");

        // Stationary detection and adaptive swipe zones
        ok(GyroCalibration.isStationary(new float[]{0.01f, -0.02f, 0.03f}, 0.12f),
                "stationary sample detected");
        ok(!GyroCalibration.isStationary(new float[]{0.5f, 0f, 0f}, 0.12f),
                "moving sample not stationary");
        ok(!GyroCalibration.isStationary(new float[]{0f, 0f}, 0.12f),
                "short sample rejected");
        ok(SwipeZones.nearestIndex(0.68f, 0.48f) == 0, "nearest default zone");
        ok(SwipeZones.nearestIndex(0.50f, 0.50f) == 1, "nearest center zone");
        float[] zn = SwipeZones.nextZone(0.68f, 0.48f);
        eq(zn[0], 0.50f, 0.001f, "next zone x");
        eq(zn[1], 0.50f, 0.001f, "next zone y");
        float[] zn2 = SwipeZones.nextZone(zn[0], zn[1]);
        eq(zn2[0], 0.32f, 0.001f, "third zone x");

        // Spike rejection and slow bias drift tracking
        float[] spike = GyroMath.limitRateStep(30f, -28f, 0.2f, -0.1f, 3.5f);
        eq(spike[0], 3.7f, 0.001f, "spike yaw clamped");
        eq(spike[1], -3.6f, 0.001f, "spike pitch clamped");
        float[] steady = GyroMath.limitRateStep(5f, 4f, 2f, 1f, 3.5f);
        eq(steady[0], 5f, 0.001f, "sustained turn not clamped");
        eq(steady[1], 4f, 0.001f, "sustained tilt not clamped");
        float[] tracked = GyroCalibration.trackBias(
                new float[]{0.01f, -0.02f, 0f}, new float[]{0.11f, -0.02f, 0.05f}, 0.10f);
        eq(tracked[0], 0.02f, 0.0001f, "bias drift tracks x");
        eq(tracked[1], -0.02f, 0.0001f, "bias drift unchanged y");
        eq(tracked[2], 0.005f, 0.0001f, "bias drift tracks z");
        float[] clampedAlpha = GyroCalibration.trackBias(
                new float[]{0f, 0f, 0f}, new float[]{1f, 1f, 1f}, 5f);
        eq(clampedAlpha[0], 1f, 0.0001f, "trackBias alpha clamped");

        // fitStroke: displacement preserved and endpoints inside safe margins
        float[] fs1 = GyroMath.fitStroke(734f, 350f, 120f, -30f, 1080f, 720f, 24f);
        eq(fs1[0], 734f, 0.001f, "fitStroke start x unchanged");
        eq(fs1[2] - fs1[0], 120f, 0.001f, "fitStroke dx preserved");
        eq(fs1[3] - fs1[1], -30f, 0.001f, "fitStroke dy preserved");
        float[] fs2 = GyroMath.fitStroke(980f, 350f, 150f, 0f, 1080f, 720f, 24f);
        ok(fs2[2] <= 1056f && fs2[0] >= 24f, "fitStroke right edge inside margin");
        eq(fs2[2] - fs2[0], 150f, 0.001f, "fitStroke shifted, dx preserved");
        float[] fs3 = GyroMath.fitStroke(40f, 350f, -400f, 0f, 1080f, 720f, 24f);
        ok(fs3[0] >= 24f && fs3[2] >= 24f, "fitStroke oversized swipe clamped inside");
        ok(!TargetMatcher.shouldDispatch(true, "com.random.craftnotes", "", "com.mojang.minecraftpe"),
                "generic craft app blocked once candidates detected");
        ok(TargetMatcher.shouldDispatch(true, "com.random.craftnotes", "", ""),
                "generic craft allowed before candidates detected");

        // Calibration stability window rejects motion / too few samples
        float[][] still = { {0.01f, -0.01f, 0f}, {0.02f, -0.01f, 0f},
                            {0.01f, -0.02f, 0.01f}, {0.01f, -0.01f, 0f},
                            {0.02f, -0.01f, 0f}, {0.01f, -0.02f, 0f},
                            {0.01f, -0.01f, 0f}, {0.02f, -0.01f, 0.01f} };
        ok(GyroCalibration.isStableWindow(still, 8, 0.30f), "stable window accepted");
        float[][] moving = still.clone();
        moving[3] = new float[]{1.2f, -0.01f, 0f};
        ok(!GyroCalibration.isStableWindow(moving, 8, 0.30f), "moving window rejected");
        ok(!GyroCalibration.isStableWindow(still, 16, 0.30f), "too few samples rejected");

        ok(TargetMatcher.containsToken(" COM.XYZ.Game , net.kdt.pojavlaunch ", "com.xyz.game"),
                "containsToken tolerant to case and spaces");
        ok(TargetMatcher.shouldDispatch(true, "COM.XYZ.GAME", "", "com.xyz.game"),
                "candidate matching case-insensitive");

        ok("com.xyz.game".equals(TargetMatcher.addCandidate("", "com.xyz.game")), "addCandidate to empty");
        ok("com.a,com.b".equals(TargetMatcher.addCandidate("com.a", "com.b")), "addCandidate appends");
        ok("com.a".equals(TargetMatcher.addCandidate("com.a", "COM.A")), "addCandidate dedups case-insensitively");
        ok("".equals(TargetMatcher.addCandidate("", "")), "addCandidate ignores empty");

        // fitStroke edge cases: tiny screen and large margins
        float[] tiny = GyroMath.fitStroke(50f, 50f, 30f, -30f, 100f, 100f, 40f);
        ok(tiny[0] >= 25f && tiny[1] >= 25f && tiny[2] <= 75f && tiny[3] <= 75f,
                "fitStroke tiny screen respects margin");
        float[] big = GyroMath.fitStroke(540f, 960f, 900f, 900f, 1080f, 1920f, 24f);
        ok(big[0] >= 24f && big[1] >= 24f && big[2] <= 1056f && big[3] <= 1896f,
                "fitStroke oversized stroke stays inside screen");
        eq(big[2] - big[0], big[3] - big[1], 0.01f, "fitStroke preserves 1:1 diagonal direction");
        eq(GyroMath.sanitizeDt(-5L), 0.016f, 0.0001f, "sanitizeDt negative delta");
        eq(GyroMath.sanitizeDt(200_000_000L), 0.016f, 0.0001f, "sanitizeDt long gap");
        eq(GyroMath.sanitizeDt(10_000_000L), 0.01f, 0.0001f, "sanitizeDt normal");
        float[] yawOnly = GyroMath.selectAxes(12f, -8f, GyroMath.AXIS_YAW_ONLY);
        eq(yawOnly[0], 12f, 0.001f, "selectAxes yaw keeps X");
        eq(yawOnly[1], 0f, 0.001f, "selectAxes yaw zeroes Y");
        float[] pitchOnly = GyroMath.selectAxes(12f, -8f, GyroMath.AXIS_PITCH_ONLY);
        eq(pitchOnly[0], 0f, 0.001f, "selectAxes pitch zeroes X");
        eq(pitchOnly[1], -8f, 0.001f, "selectAxes pitch keeps Y");
        eq(GyroMath.nonlinearGain(0f, 0.7f, 1.5f, 30f), 0.7f, 0.001f, "nonlinearGain at rest");
        ok(GyroMath.nonlinearGain(120f, 0.7f, 1.5f, 30f) > 1.4f, "nonlinearGain fast turn boosted");

        eq(GyroMath.cancelDurationBoost(0), 1f, 0.001f, "cancel boost zero");
        eq(GyroMath.cancelDurationBoost(1), 1.25f, 0.001f, "cancel boost one");
        eq(GyroMath.cancelDurationBoost(2), 1.5f, 0.001f, "cancel boost two");
        eq(GyroMath.cancelDurationBoost(3), 1.75f, 0.001f, "cancel boost three");
        eq(GyroMath.cancelDurationBoost(20), 1.75f, 0.001f, "cancel boost capped");
        eq(GyroMath.cancelDurationBoost(-5), 1f, 0.001f, "cancel boost negative");

        // DeviceProfile: Redmi Note 12 / HyperOS 2 tuning
        ok(DeviceProfile.isXiaomi("Xiaomi"), "Xiaomi detected");
        ok(DeviceProfile.isXiaomi("Redmi"), "Redmi detected");
        ok(DeviceProfile.isXiaomi("POCO"), "POCO detected");
        ok(!DeviceProfile.isXiaomi("Samsung"), "non-Xiaomi rejected");
        eq(DeviceProfile.recommendedGestureIntervalMs(90f), 12f, 0.01f, "90 Hz gesture gap 12 ms");
        eq(DeviceProfile.recommendedGestureIntervalMs(60f), 17f, 0.01f, "60 Hz gesture gap 17 ms");
        eq(DeviceProfile.recommendedGestureIntervalMs(120f), 12f, 0.01f, "120 Hz gesture gap clamped 12 ms");
        eq(DeviceProfile.recommendedGestureIntervalMs(0f), 17f, 0.01f, "invalid refresh falls back to 60 Hz");
        eq(DeviceProfile.recommendedSensorRate(true, 90f), DeviceProfile.RATE_GAME, 0.01f, "Redmi balanced sensor rate");
        eq(DeviceProfile.recommendedSensorRate(false, 60f), DeviceProfile.RATE_GAME, 0.01f, "generic 60 Hz game sensor rate");
        eq(DeviceProfile.recommendedSmoothing(true, 90f), 0.55f, 0.001f, "Redmi balanced smoothing");
        eq(DeviceProfile.recommendedDeadzone(true, 90f), 0.08f, 0.001f, "Redmi deadzone");
        ok(DeviceProfile.isHyperOs2("OS2.0.1.0", "OS2.0.1"), "HyperOS 2 detected");
        ok(!DeviceProfile.isHyperOs2("OS1.0.2", "OS1.0.2"), "HyperOS 1 not confused with 2");
        System.out.println("---");
        System.out.println("Passed: " + passed + " Failed: " + failed);
        if (failed > 0) System.exit(1);
    }
}
