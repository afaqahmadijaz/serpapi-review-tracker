package com.reviewtracker.util;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Small helpers for reading environment variables and encoding URL parameters.
 */
public final class EnvUtils {

    private EnvUtils() {
    }

    /**
     * Reads a required environment variable.
     *
     * @throws IllegalStateException if the variable is missing or blank
     */
    public static String mustEnv(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Error: " + key + " is not set.\n" + "Set it with: export " + key + "=your_key_here\n" + "See README for all required environment variables.");
        }
        return value.trim();
    }

    /**
     * Parses a double from text, returning {@code defaultValue} when blank or invalid.
     */
    public static double parseDouble(String value, double defaultValue) {
        try {
            if (value == null || value.isBlank()) {
                return defaultValue;
            }
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /** URL-encodes a value for safe use inside query strings. */
    public static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
