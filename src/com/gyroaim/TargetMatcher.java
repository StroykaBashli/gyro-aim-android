package com.gyroaim;

import java.util.Locale;

/**
 * Pure logic for deciding whether the foreground app should receive gyro gestures.
 * Must work with official Minecraft Bedrock as well as modded / repackaged ("pirate")
 * builds and PojavLauncher, which use different package names.
 */
public final class TargetMatcher {

    public static final String OFFICIAL_PACKAGE = "com.mojang.minecraftpe";

    private TargetMatcher() {}

    /**
     * Does the foreground package look like the target game?
     * If an explicit target is configured, require an exact match.
     * Otherwise use a permissive heuristic over known Minecraft-like package names.
     */
    public static boolean isGamePackage(String foregroundPackage, String targetPackage) {
        if (foregroundPackage == null || foregroundPackage.isEmpty()) return false;
        if (targetPackage != null && !targetPackage.isEmpty()) {
            return targetPackage.equals(foregroundPackage);
        }
        String lower = foregroundPackage.toLowerCase(Locale.ROOT);
        return lower.contains("minecraft")
                || lower.contains("mojang")
                || lower.contains("pojav")
                || lower.contains("bedrock")
                || lower.contains("mcpe")
                || lower.contains("mcbedrock")
                || lower.contains("minecraftpe")
                || lower.contains("craft");
    }

    /**
     * @param restrictToGame  if false, gestures are allowed in any foreground app
     * @param foregroundPackage currently active window package
     * @param targetPackage   user-selected exact package, or empty for auto/heuristic
     */
    public static boolean shouldDispatch(boolean restrictToGame, String foregroundPackage, String targetPackage) {
        if (!restrictToGame) return true;
        return isGamePackage(foregroundPackage, targetPackage);
    }
}
