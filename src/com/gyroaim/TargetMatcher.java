package com.gyroaim;

import java.util.Locale;

/**
 * Pure logic for deciding whether the foreground app should receive gyro gestures.
 * Works with official Minecraft Bedrock as well as modded / repackaged ("pirate")
 * builds and PojavLauncher, which often use completely different package names.
 */
public final class TargetMatcher {

    public static final String OFFICIAL_PACKAGE = "com.mojang.minecraftpe";

    private TargetMatcher() {}

    /**
     * Does the foreground package look like the target game?
     * Priority: explicit user choice > auto-detected candidates (by app label or package)
     * > keyword heuristic on the package name.
     */
    public static boolean isGamePackage(String foregroundPackage, String targetPackage,
                                        String candidatesCsv) {
        if (foregroundPackage == null || foregroundPackage.isEmpty()) return false;
        if (targetPackage != null && !targetPackage.isEmpty()) {
            return targetPackage.equals(foregroundPackage);
        }
        if (containsToken(candidatesCsv, foregroundPackage)) return true;

        String lower = foregroundPackage.toLowerCase(Locale.ROOT);
        return lower.contains("minecraft")
                || lower.contains("mojang")
                || lower.contains("pojav")
                || lower.contains("bedrock")
                || lower.contains("mcpe")
                || lower.contains("mcbedrock")
                || lower.contains("minecraftpe")
                // Generic "craft" is accepted only before label-based candidates exist,
                // so unrelated apps are not matched once real Minecraft is detected.
                || (lower.contains("craft") && (candidatesCsv == null || candidatesCsv.isEmpty()));
    }

    public static boolean isGamePackage(String foregroundPackage, String targetPackage) {
        return isGamePackage(foregroundPackage, targetPackage, "");
    }

    /** Does a comma-separated list of package names contain this exact package? */
    public static boolean containsToken(String csv, String token) {
        if (csv == null || csv.isEmpty() || token == null || token.isEmpty()) return false;
        String needle = token.toLowerCase(Locale.ROOT);
        for (String part : csv.split(",")) {
            if (needle.equals(part.trim().toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    /** Add a package to the auto-detected candidate CSV, avoiding duplicates. */
    public static String addCandidate(String csv, String pkg) {
        if (pkg == null || pkg.trim().isEmpty()) return csv == null ? "" : csv;
        String p = pkg.trim();
        if (containsToken(csv, p)) return csv == null ? "" : csv;
        if (csv == null || csv.trim().isEmpty()) return p;
        return csv.trim() + "," + p;
    }

    /** True if an app label / package name looks like Minecraft (for auto-detection). */
    public static boolean looksLikeMinecraft(String label, String packageName) {
        String a = label == null ? "" : label.toLowerCase(Locale.ROOT);
        String b = packageName == null ? "" : packageName.toLowerCase(Locale.ROOT);
        String[] keys = {"minecraft", "майнкрафт", "mcpe", "bedrock", "pojav", "craft", "mojang", "pirate"};
        for (String k : keys) {
            if (a.contains(k) || b.contains(k)) return true;
        }
        return false;
    }

    /**
     * @param restrictToGame  if false, gestures are allowed in any foreground app
     * @param foregroundPackage currently active window package
     * @param targetPackage   user-selected exact package, or empty for auto
     * @param candidatesCsv   auto-detected candidate packages (CSV)
     */
    public static boolean shouldDispatch(boolean restrictToGame, String foregroundPackage,
                                         String targetPackage, String candidatesCsv) {
        if (!restrictToGame) return true;
        return isGamePackage(foregroundPackage, targetPackage, candidatesCsv);
    }
}
