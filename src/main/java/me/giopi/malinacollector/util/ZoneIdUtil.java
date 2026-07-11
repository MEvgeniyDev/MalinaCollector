/*
 * Decompiled with CFR 0.152.
 */
package me.giopi.malinacollector.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

public final class ZoneIdUtil {
    private ZoneIdUtil() {
    }

    public static String toSlug(String input) {
        if (input == null || input.trim().isEmpty()) {
            return "zone";
        }
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("_+", "_").replaceAll("^_+", "").replaceAll("_+$", "");
        return normalized.trim().isEmpty() ? "zone" : normalized;
    }

    public static String uniqueSlug(String displayName, Set<String> existingIds) {
        String candidate;
        String base = ZoneIdUtil.toSlug(displayName);
        if (!existingIds.contains(base)) {
            return base;
        }
        int index = 2;
        while (existingIds.contains(candidate = base + "_" + index)) {
            ++index;
        }
        return candidate;
    }
}
