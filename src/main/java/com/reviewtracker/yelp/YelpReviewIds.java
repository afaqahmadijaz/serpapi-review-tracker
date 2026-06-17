package com.reviewtracker.yelp;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds a stable custom ID for Yelp reviews because SerpApi does not provide {@code review_id}.
 * <p>
 * ID format: {@code user_id|date|rating|first80CharsOfReviewText}
 */
public final class YelpReviewIds {

    private YelpReviewIds() {
    }

    /**
     * Creates a composite ID from fields that stay stable across repeated API calls.
     */
    public static String fromReview(JsonNode review) {
        String userId = review.path("user").path("user_id").asText("");
        String date = review.path("date").asText("");
        String rating = review.path("rating").asText("");
        String text = review.path("comment").path("text").asText("");
        String shortText = text.length() > 80 ? text.substring(0, 80) : text;
        return String.join("|", userId, date, rating, shortText);
    }
}
