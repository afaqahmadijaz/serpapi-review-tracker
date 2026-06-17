package com.reviewtracker.stats;

/**
 * Rating distribution and average computed from a full review cache.
 * <p>
 * {@code counts[1]} through {@code counts[5]} hold the number of reviews at each star level.
 */
public record ReviewStats(
        long[] counts,
        long totalCount,
        double average
) {

    /** Creates an empty stats object with zeroed counts. */
    public static ReviewStats empty() {
        return new ReviewStats(new long[6], 0, 0.0);
    }
}
