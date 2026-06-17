package com.reviewtracker.config;

import com.reviewtracker.util.EnvUtils;

import java.util.Optional;

/**
 * Application configuration loaded once at startup from environment variables.
 * <p>
 * Required for Google runs:
 * <ul>
 *   <li>{@code SERPAPI_API_KEY}</li>
 *   <li>{@code SERPAPI_PLACE_ID}</li>
 * </ul>
 * Required for Yelp runs:
 * <ul>
 *   <li>{@code SERPAPI_API_KEY}</li>
 *   <li>{@code SERPAPI_YELP_PLACE_ID}</li>
 * </ul>
 * Optional (both platforms):
 * <ul>
 *   <li>{@code TARGET_AVG} — projection target average (default 4.60)</li>
 *   <li>{@code PROJECTION_STAR} — assumed star rating of future reviews (default 5)</li>
 *   <li>{@code QUERY} — optional text filter inside reviews</li>
 * </ul>
 * Google-only optional:
 * <ul>
 *   <li>{@code FORCE_FULL_BACKFILL} — rebuild cache and delete Google CSV (default false)</li>
 * </ul>
 * Yelp-only optional:
 * <ul>
 *   <li>{@code YELP_RATING} — rating filter, e.g. {@code 5} or {@code 5,4,3}</li>
 * </ul>
 */
public record AppConfig(
        String serpApiKey,
        String googlePlaceId,
        String yelpPlaceId,
        double targetAvg,
        int projectionStar,
        String query,
        boolean forceFullBackfill,
        String yelpRating
) {

    /**
     * Reads all known environment variables and applies documented defaults.
     */
    public static AppConfig fromEnvironment() {
        return new AppConfig(
                EnvUtils.mustEnv("SERPAPI_API_KEY"),
                Optional.ofNullable(System.getenv("SERPAPI_PLACE_ID")).orElse("").trim(),
                Optional.ofNullable(System.getenv("SERPAPI_YELP_PLACE_ID")).orElse("").trim(),
                EnvUtils.parseDouble(System.getenv("TARGET_AVG"), 4.60),
                (int) EnvUtils.parseDouble(System.getenv("PROJECTION_STAR"), 5),
                Optional.ofNullable(System.getenv("QUERY")).orElse("").trim(),
                Boolean.parseBoolean(Optional.ofNullable(System.getenv("FORCE_FULL_BACKFILL")).orElse("false")),
                Optional.ofNullable(System.getenv("YELP_RATING")).orElse("").trim()
        );
    }

    /** Validates Google-specific required fields before a Google run. */
    public void requireGoogle() {
        if (googlePlaceId.isBlank()) {
            throw new IllegalStateException("Error: SERPAPI_PLACE_ID is not set.\n" + "Set it with: export SERPAPI_PLACE_ID=your_place_id_here\n" + "See README for all required environment variables.");
        }
    }

    /** Validates Yelp-specific required fields before a Yelp run. */
    public void requireYelp() {
        if (yelpPlaceId.isBlank()) {
            throw new IllegalStateException("Error: SERPAPI_YELP_PLACE_ID is not set.\n" + "Set it with: export SERPAPI_YELP_PLACE_ID=your_place_id_here\n" + "See README for all required environment variables.");
        }
    }
}
