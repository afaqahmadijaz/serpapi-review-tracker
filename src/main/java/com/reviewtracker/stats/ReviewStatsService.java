package com.reviewtracker.stats;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;

/**
 * Shared business logic for star-distribution stats and target-average projections.
 * <p>
 * Both Google and Yelp trackers use the same math; this class keeps that logic in one tested place.
 */
public final class ReviewStatsService {

    public ReviewStatsService() {
    }

    /**
     * Computes 1–5 star counts and the weighted average from cached review JSON.
     * Reviews with missing or out-of-range ratings are skipped.
     */
    public ReviewStats computeStats(ArrayNode reviews) {
        ReviewStats stats = ReviewStats.empty();
        long[] counts = stats.counts();
        long totalCount = 0;
        double ratingSum = 0;

        for (JsonNode review : reviews) {
            int rating = review.path("rating").asInt(0);
            if (rating >= 1 && rating <= 5) {
                counts[rating]++;
                totalCount++;
                ratingSum += rating;
            }
        }

        double average = totalCount > 0 ? ratingSum / totalCount : 0.0;
        return new ReviewStats(counts, totalCount, average);
    }

    /**
     * Projects how many additional {@code futureRating}-star reviews are needed to reach {@code targetAverage}.
     * <p>
     * Formula (solve for x in {@code (A*N + r*x) / (N + x) >= T}):
     * <pre>
     * x >= N * (T - A) / (r - T)
     * </pre>
     *
     * @param totalReviews   current review count (N)
     * @param currentAverage current weighted average (A)
     * @param targetAverage  desired average (T)
     * @param futureRating   assumed star rating of future reviews (r)
     * @return needed review count, {@code 0} if already at target, or {@link Long#MAX_VALUE} if impossible
     */
    public long neededReviews(long totalReviews, double currentAverage, double targetAverage, int futureRating) {
        if (targetAverage <= currentAverage) {
            return 0;
        }
        if (futureRating <= targetAverage) {
            return Long.MAX_VALUE;
        }
        return (long) Math.ceil((totalReviews * (targetAverage - currentAverage)) / (futureRating - targetAverage));
    }

    /** Formats a human-readable projection sentence for summary files. */
    public String formatProjection(long needed, double targetAverage, int projectionStar) {
        if (needed == 0) {
            return String.format("Already at or above target %.2f. No additional %d-star reviews required.",
                    targetAverage, projectionStar);
        }
        if (needed == Long.MAX_VALUE) {
            return String.format("It's not possible to reach %.2f using only %d-star reviews.",
                    targetAverage, projectionStar);
        }
        return String.format("You need approximately %,d additional %d-star reviews to reach %.2f.",
                needed, projectionStar, targetAverage);
    }
}
