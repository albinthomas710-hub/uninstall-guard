package com.local.uninstallguard;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Local-only SharedPreferences store for UninstallGuard (v1.4.0).
 * Holds protected packages, cached display labels, lock mode/timer, salted SHA-256 PIN hash,
 * and a compact local-only decision log (last 20 block events) for full transparency.
 *
 * Uses Android's monotonic clock (SystemClock.elapsedRealtime()) + BOOT_COUNT so manually
 * changing the phone's Date & Time forward cannot bypass an active lock timer.
 */
public final class GuardPrefs {

    public static final String PREFS_NAME = "uninstall_guard_prefs";

    public static final String MODE_NONE = "none";
    public static final String MODE_TIMER = "timer";
    public static final String MODE_PIN = "pin";
    public static final String MODE_BOTH = "both";

    private static final String KEY_PROTECTED_PKGS = "protected_pkgs";
    private static final String KEY_PROTECTED_LABELS = "protected_labels";
    private static final String KEY_LOCK_MODE = "lock_mode";
    private static final String KEY_LOCK_UNTIL_MS = "lock_until_ms"; // Legacy fallback only
    private static final String KEY_PIN_SALT = "pin_salt";
    private static final String KEY_PIN_HASH = "pin_hash";
    private static final String KEY_LAST_BLOCK_MS = "last_block_ms";
    private static final String KEY_DECISION_LOG = "decision_log";

    // Anti-clock-tamper monotonic anchor keys
    private static final String KEY_REMAINING_ANCHOR_MS = "remaining_anchor_ms";
    private static final String KEY_ELAPSED_ANCHOR_MS = "elapsed_anchor_ms";
    private static final String KEY_BOOT_COUNT = "boot_count";
    private static final String KEY_TRUSTED_WALL_MS = "trusted_wall_ms";

    private static final long REANCHOR_INTERVAL_MS = 60L * 1000L;
    private static final long MAX_OFFLINE_REBOOT_CREDIT_MS = 24L * 3600L * 1000L;
    private static final int MAX_LOG_ENTRIES = 20;

    private GuardPrefs() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static int getBootCount(Context ctx) {
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (Exception e) {
            return -1;
        }
    }

    public static Set<String> getProtectedPackages(Context ctx) {
        Set<String> saved = prefs(ctx).getStringSet(KEY_PROTECTED_PKGS, null);
        if (saved == null) {
            return new HashSet<>();
        }
        return new HashSet<>(saved);
    }

    public static Set<String> getProtectedLabels(Context ctx) {
        Set<String> saved = prefs(ctx).getStringSet(KEY_PROTECTED_LABELS, null);
        if (saved == null) {
            return new HashSet<>();
        }
        return new HashSet<>(saved);
    }

    public static void setProtectedApps(Context ctx, Set<String> packages, Set<String> labels) {
        Set<String> cleanLabels = new HashSet<>();
        for (String label : labels) {
            if (label != null) {
                String trimmed = label.trim().toLowerCase(Locale.US);
                if (trimmed.length() >= 2) {
                    cleanLabels.add(trimmed);
                }
            }
        }
        prefs(ctx).edit()
                .putStringSet(KEY_PROTECTED_PKGS, new HashSet<>(packages))
                .putStringSet(KEY_PROTECTED_LABELS, cleanLabels)
                .apply();
    }

    public static String getLockMode(Context ctx) {
        String mode = prefs(ctx).getString(KEY_LOCK_MODE, MODE_NONE);
        if (MODE_TIMER.equals(mode) || MODE_BOTH.equals(mode)) {
            if (computeRemainingInternal(ctx) <= 0L) {
                unlockAll(ctx);
                return MODE_NONE;
            }
        }
        return mode;
    }

    public static boolean hasPin(Context ctx) {
        String hash = prefs(ctx).getString(KEY_PIN_HASH, "");
        return hash != null && !hash.isEmpty();
    }

    public static boolean isLocked(Context ctx) {
        return !MODE_NONE.equals(getLockMode(ctx));
    }

    public static long getRemainingMs(Context ctx) {
        String mode = prefs(ctx).getString(KEY_LOCK_MODE, MODE_NONE);
        if (MODE_TIMER.equals(mode) || MODE_BOTH.equals(mode)) {
            long rem = computeRemainingInternal(ctx);
            if (rem <= 0L) {
                unlockAll(ctx);
                return 0L;
            }
            return rem;
        }
        return 0L;
    }

    /**
     * Computes remaining lock time using monotonic elapsedRealtime() within the same boot.
     * On reboot, credits wall-clock delta capped to 24h so jumping the clock forward + rebooting
     * cannot prematurely unlock a multi-day lock.
     */
    private static long computeRemainingInternal(Context ctx) {
        SharedPreferences p = prefs(ctx);
        long nowElapsed = SystemClock.elapsedRealtime();
        long nowWall = System.currentTimeMillis();
        int currentBoot = getBootCount(ctx);

        // Migrate any active legacy timer cleanly to monotonic anchor format.
        if (!p.contains(KEY_REMAINING_ANCHOR_MS)) {
            long legacyUntil = p.getLong(KEY_LOCK_UNTIL_MS, 0L);
            long rem = Math.max(0L, legacyUntil - nowWall);
            p.edit()
                    .putLong(KEY_REMAINING_ANCHOR_MS, rem)
                    .putLong(KEY_ELAPSED_ANCHOR_MS, nowElapsed)
                    .putInt(KEY_BOOT_COUNT, currentBoot)
                    .putLong(KEY_TRUSTED_WALL_MS, nowWall)
                    .apply();
            return rem;
        }

        long anchorRemaining = p.getLong(KEY_REMAINING_ANCHOR_MS, 0L);
        long anchorElapsed = p.getLong(KEY_ELAPSED_ANCHOR_MS, nowElapsed);
        int savedBoot = p.getInt(KEY_BOOT_COUNT, currentBoot);
        long trustedWall = p.getLong(KEY_TRUSTED_WALL_MS, nowWall);

        boolean sameBoot = (savedBoot == currentBoot || savedBoot == -1 || currentBoot == -1)
                && nowElapsed >= anchorElapsed;

        if (sameBoot) {
            long elapsedDelta = nowElapsed - anchorElapsed;
            long remaining = Math.max(0L, anchorRemaining - elapsedDelta);
            if (elapsedDelta >= REANCHOR_INTERVAL_MS) {
                // Advance trusted wall time strictly using monotonic elapsedDelta (ignores fake clock jumps).
                p.edit()
                        .putLong(KEY_REMAINING_ANCHOR_MS, remaining)
                        .putLong(KEY_ELAPSED_ANCHOR_MS, nowElapsed)
                        .putInt(KEY_BOOT_COUNT, currentBoot)
                        .putLong(KEY_TRUSTED_WALL_MS, trustedWall + elapsedDelta)
                        .apply();
            }
            return remaining;
        }

        // Reboot occurred: credit offline time up to 24h max per reboot.
        long rawWallDelta = Math.max(0L, nowWall - trustedWall);
        long creditedOffline = Math.min(rawWallDelta, MAX_OFFLINE_REBOOT_CREDIT_MS);
        long newRemaining = Math.max(0L, anchorRemaining - creditedOffline);

        p.edit()
                .putLong(KEY_REMAINING_ANCHOR_MS, newRemaining)
                .putLong(KEY_ELAPSED_ANCHOR_MS, nowElapsed)
                .putInt(KEY_BOOT_COUNT, currentBoot)
                .putLong(KEY_TRUSTED_WALL_MS, trustedWall + creditedOffline)
                .apply();
        return newRemaining;
    }

    public static void startLock(Context ctx, String mode, long durationMs, String plainPin) {
        SharedPreferences.Editor editor = prefs(ctx).edit();
        editor.putString(KEY_LOCK_MODE, mode);

        if (MODE_TIMER.equals(mode) || MODE_BOTH.equals(mode)) {
            long safeDuration = Math.max(1000L, durationMs);
            long nowWall = System.currentTimeMillis();
            editor.putLong(KEY_REMAINING_ANCHOR_MS, safeDuration);
            editor.putLong(KEY_ELAPSED_ANCHOR_MS, SystemClock.elapsedRealtime());
            editor.putInt(KEY_BOOT_COUNT, getBootCount(ctx));
            editor.putLong(KEY_TRUSTED_WALL_MS, nowWall);
            editor.putLong(KEY_LOCK_UNTIL_MS, nowWall + safeDuration);
        } else {
            editor.remove(KEY_REMAINING_ANCHOR_MS);
            editor.remove(KEY_ELAPSED_ANCHOR_MS);
            editor.remove(KEY_BOOT_COUNT);
            editor.remove(KEY_TRUSTED_WALL_MS);
            editor.putLong(KEY_LOCK_UNTIL_MS, 0L);
        }

        if ((MODE_PIN.equals(mode) || MODE_BOTH.equals(mode)) && plainPin != null && !plainPin.isEmpty()) {
            byte[] saltBytes = new byte[16];
            new SecureRandom().nextBytes(saltBytes);
            String saltB64 = Base64.encodeToString(saltBytes, Base64.NO_WRAP);
            String hashB64 = sha256Base64(saltBytes, plainPin);
            editor.putString(KEY_PIN_SALT, saltB64);
            editor.putString(KEY_PIN_HASH, hashB64);
        } else {
            editor.remove(KEY_PIN_SALT);
            editor.remove(KEY_PIN_HASH);
        }

        editor.apply();
    }

    public static void extendLock(Context ctx, long addMs) {
        String mode = getLockMode(ctx);
        if (!MODE_TIMER.equals(mode) && !MODE_BOTH.equals(mode)) {
            return;
        }
        if (addMs <= 0L) {
            return;
        }
        SharedPreferences p = prefs(ctx);
        long currentRemaining = computeRemainingInternal(ctx);
        long updatedRemaining = currentRemaining + addMs;
        // Preserve trustedWall instead of snapping to System.currentTimeMillis() (resists clock jumps).
        long trustedWall = p.getLong(KEY_TRUSTED_WALL_MS, System.currentTimeMillis());
        long nowElapsed = SystemClock.elapsedRealtime();
        long prevElapsed = p.getLong(KEY_ELAPSED_ANCHOR_MS, nowElapsed);
        long safeDelta = nowElapsed >= prevElapsed ? (nowElapsed - prevElapsed) : 0L;
        long updatedTrustedWall = trustedWall + safeDelta;

        p.edit()
                .putLong(KEY_REMAINING_ANCHOR_MS, updatedRemaining)
                .putLong(KEY_ELAPSED_ANCHOR_MS, nowElapsed)
                .putInt(KEY_BOOT_COUNT, getBootCount(ctx))
                .putLong(KEY_TRUSTED_WALL_MS, updatedTrustedWall)
                .putLong(KEY_LOCK_UNTIL_MS, updatedTrustedWall + updatedRemaining)
                .apply();
    }

    public static boolean verifyPin(Context ctx, String candidatePin) {
        if (candidatePin == null || candidatePin.isEmpty()) {
            return false;
        }
        String saltB64 = prefs(ctx).getString(KEY_PIN_SALT, "");
        String expectedB64 = prefs(ctx).getString(KEY_PIN_HASH, "");
        if (saltB64.isEmpty() || expectedB64.isEmpty()) {
            return false;
        }
        try {
            byte[] saltBytes = Base64.decode(saltB64, Base64.NO_WRAP);
            byte[] actualHash = sha256Bytes(saltBytes, candidatePin);
            byte[] expectedHash = Base64.decode(expectedB64, Base64.NO_WRAP);
            return MessageDigest.isEqual(actualHash, expectedHash);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static void unlockAll(Context ctx) {
        prefs(ctx).edit()
                .putString(KEY_LOCK_MODE, MODE_NONE)
                .putLong(KEY_LOCK_UNTIL_MS, 0L)
                .remove(KEY_REMAINING_ANCHOR_MS)
                .remove(KEY_ELAPSED_ANCHOR_MS)
                .remove(KEY_BOOT_COUNT)
                .remove(KEY_TRUSTED_WALL_MS)
                .remove(KEY_PIN_SALT)
                .remove(KEY_PIN_HASH)
                .apply();
    }

    // ---- Local-only Decision Log (last 20 block events, never leaves the device) ----

    public static void appendBlockLog(Context ctx, String pkg, String reason, String detail) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String shortPkg = pkg == null ? "?" : pkg.replace("com.android.", "").replace("com.google.android.", "g.");
        String cleanDetail = (detail == null || detail.trim().isEmpty()) ? "" : (" [" + detail.trim() + "]");
        String entry = time + " • " + shortPkg + " → " + reason + cleanDetail;

        List<String> lines = getBlockLog(ctx);
        lines.add(0, entry);
        while (lines.size() > MAX_LOG_ENTRIES) {
            lines.remove(lines.size() - 1);
        }
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) joined.append('\n');
            joined.append(lines.get(i));
        }
        prefs(ctx).edit().putString(KEY_DECISION_LOG, joined.toString()).apply();
    }

    public static List<String> getBlockLog(Context ctx) {
        String raw = prefs(ctx).getString(KEY_DECISION_LOG, "");
        List<String> result = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        String[] split = raw.split("\n");
        for (String line : split) {
            if (!line.trim().isEmpty()) {
                result.add(line);
            }
        }
        return result;
    }

    public static void clearBlockLog(Context ctx) {
        prefs(ctx).edit().remove(KEY_DECISION_LOG).apply();
    }

    public static boolean shouldThrottleBlock(Context ctx, long cooldownMs) {
        long now = SystemClock.elapsedRealtime();
        long last = prefs(ctx).getLong(KEY_LAST_BLOCK_MS, 0L);
        if (now >= last && now - last < cooldownMs) {
            return true;
        }
        prefs(ctx).edit().putLong(KEY_LAST_BLOCK_MS, now).apply();
        return false;
    }

    private static byte[] sha256Bytes(byte[] salt, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            md.update(pin.getBytes(StandardCharsets.UTF_8));
            return md.digest();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String sha256Base64(byte[] salt, String pin) {
        return Base64.encodeToString(sha256Bytes(salt, pin), Base64.NO_WRAP);
    }

    public static String formatRemaining(long remainingMs) {
        if (remainingMs <= 0L) {
            return "0s";
        }
        long totalSeconds = remainingMs / 1000L;
        long years = totalSeconds / (365L * 86400L);
        long rem = totalSeconds % (365L * 86400L);
        long months = rem / (30L * 86400L);
        rem %= (30L * 86400L);
        long days = rem / 86400L;
        rem %= 86400L;
        long hours = rem / 3600L;
        rem %= 3600L;
        long minutes = rem / 60L;
        long seconds = rem % 60L;

        StringBuilder sb = new StringBuilder();
        if (years > 0) sb.append(years).append("y ");
        if (months > 0) sb.append(months).append("mo ");
        if (days > 0) sb.append(days).append("d ");
        sb.append(String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds));
        return sb.toString().trim();
    }

    public static Set<String> unmodifiableEmpty() {
        return Collections.emptySet();
    }
}
