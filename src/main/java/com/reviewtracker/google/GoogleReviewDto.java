package com.reviewtracker.google;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Typed view of a Google Maps review JSON object from SerpApi.
 * <p>
 * The cache still stores raw {@link JsonNode} for backward compatibility; this DTO is used
 * when flattening reviews into CSV rows so field access is explicit and documented.
 */
public record GoogleReviewDto(
        String reviewId,
        String rating,
        String date,
        String isoDate,
        String isoDateOfLastEdit,
        String source,
        String link,
        String userName,
        String userLink,
        String contributorId,
        boolean localGuide,
        String userReviews,
        String userPhotos,
        String reviewText,
        String responseSnippet,
        String responseIsoDate
) {

    /**
     * Maps a SerpApi Google review JSON node into a flat DTO.
     */
    public static GoogleReviewDto fromJson(JsonNode review) {
        JsonNode user = review.path("user");
        JsonNode responseNode = review.path("response");

        String reviewText;
        if (review.has("extracted_snippet") && review.path("extracted_snippet").has("original")) {
            reviewText = text(review.path("extracted_snippet"), "original");
        } else {
            reviewText = text(review, "snippet");
        }

        String responseSnippet = "";
        String responseIsoDate = "";
        if (!responseNode.isMissingNode() && !responseNode.isNull()) {
            if (responseNode.has("extracted_snippet")) {
                responseSnippet = text(responseNode.path("extracted_snippet"), "original");
            } else {
                responseSnippet = text(responseNode, "snippet");
            }
            responseIsoDate = text(responseNode, "iso_date");
        }

        return new GoogleReviewDto(
                text(review, "review_id"),
                text(review, "rating"),
                text(review, "date"),
                text(review, "iso_date"),
                text(review, "iso_date_of_last_edit"),
                text(review, "source"),
                text(review, "link"),
                text(user, "name"),
                text(user, "link"),
                text(user, "contributor_id"),
                user.path("local_guide").asBoolean(false),
                text(user, "reviews"),
                text(user, "photos"),
                reviewText,
                responseSnippet,
                responseIsoDate
        );
    }

    /** Converts this DTO into a CSV row matching the Google history export columns. */
    public String[] toCsvRow() {
        return new String[]{
                reviewId,
                rating,
                date,
                isoDate,
                isoDateOfLastEdit,
                userName,
                userLink,
                contributorId,
                String.valueOf(localGuide),
                userReviews,
                userPhotos,
                source,
                link,
                reviewText,
                responseSnippet,
                responseIsoDate
        };
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? "" : value.asText("");
    }
}
