package com.local.uninstallguard;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Local-only SharedPreferences store for UninstallGuard.
 * Holds protected packages, cached display labels, lock mode/timer, and salted SHA-256 PIN hash.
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
    private static final String KEY_LOCK_UNTIL_MS = "lock_until_ms";
    private static final String KEY_PIN_SALT = "pin_salt";
    private static final String KEY_PIN_HASH = "pin_hash";
    private static final String KEY_LAST_BLOCK_MS = "last_block_ms";

    private GuardPrefs() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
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
            if (System.currentTimeMillis() >= getLockUntilMs(ctx)) {
                unlockAll(ctx);
                return MODE_NONE;
            }
        }
        return mode;
    }

    public static long getLockUntilMs(Context ctx) {
        return prefs(ctx).getLong(KEY_LOCK_UNTIL_MS, 0L);
    }

    public static boolean hasPin(Context ctx) {
        String hash = prefs(ctx).getString(KEY_PIN_HASH, "");
        return hash != null && !hash.isEmpty();
    }

    public static boolean isLocked(Context ctx) {
        String mode = getLockMode(ctx);
        return !MODE_NONE.equals(mode);
    }

    public static long getRemainingMs(Context ctx) {
        String mode = getLockMode(ctx);
        if (MODE_TIMER.equals(mode) || MODE_BOTH.equals(mode)) {
            return Math.max(0L, getLockUntilMs(ctx) - System.currentTimeMillis());
        }
        return 0L;
    }

    public static void startLock(Context ctx, String mode, long durationMs, String plainPin) {
        SharedPreferences.Editor editor = prefs(ctx).edit();
        editor.putString(KEY_LOCK_MODE, mode);

        if (MODE_TIMER.equals(mode) || MODE_BOTH.equals(mode)) {
            editor.putLong(KEY_LOCK_UNTIL_MS, System.currentTimeMillis() + Math.max(1000L, durationMs));
        } else {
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
        long currentEnd = Math.max(getLockUntilMs(ctx), System.currentTimeMillis());
        prefs(ctx).edit()
                .putLong(KEY_LOCK_UNTIL_MS, currentEnd + addMs)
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
                .remove(KEY_PIN_SALT)
                .remove(KEY_PIN_HASH)
                .apply();
    }

    public static boolean shouldThrottleBlock(Context ctx, long cooldownMs) {
        long now = System.currentTimeMillis();
        long last = prefs(ctx).getLong(KEY_LAST_BLOCK_MS, 0L);
        if (now - last < cooldownMs) {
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
