package com.reviewtracker.yelp;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Typed view of a Yelp review JSON object from SerpApi.
 * <p>
 * Used when flattening reviews into CSV rows. The on-disk cache still stores raw JSON.
 */
public record YelpReviewDto(
        String reviewId,
        String rating,
        String date,
        String userName,
        String userId,
        String userLink,
        String userAddress,
        String userFriends,
        String userPhotos,
        String userReviews,
        String eliteYear,
        String reviewText,
        String reviewLanguage,
        String useful,
        String funny,
        String cool,
        String photoCount,
        String photoLinks,
        String ownerReply,
        String ownerReplyDate,
        String ownerName,
        String ownerRole
) {

    /**
     * Maps a SerpApi Yelp review JSON node into a flat DTO.
     */
    public static YelpReviewDto fromJson(JsonNode review) {
        JsonNode user = review.path("user");
        JsonNode comment = review.path("comment");
        JsonNode feedback = review.path("feedback");

        String photoCount = "0";
        String photoLinks = "";
        JsonNode photos = review.path("photos");
        if (photos.isArray()) {
            photoCount = String.valueOf(photos.size());
            List<String> links = new ArrayList<>();
            for (JsonNode photo : photos) {
                links.add(photo.path("link").asText(""));
            }
            photoLinks = String.join(" | ", links);
        }

        String ownerReply = "";
        String ownerReplyDate = "";
        String ownerName = "";
        String ownerRole = "";
        JsonNode ownerReplies = review.path("owner_replies");
        if (ownerReplies.isArray() && !ownerReplies.isEmpty()) {
            JsonNode reply = ownerReplies.get(0);
            ownerReply = reply.path("comment").asText("");
            ownerReplyDate = reply.path("date").asText("");
            ownerName = reply.path("owner").path("name").asText("");
            ownerRole = reply.path("owner").path("role").asText("");
        }

        return new YelpReviewDto(
                YelpReviewIds.fromReview(review),
                review.path("rating").asText(""),
                review.path("date").asText(""),
                user.path("name").asText(""),
                user.path("user_id").asText(""),
                user.path("link").asText(""),
                user.path("address").asText(""),
                user.path("friends").asText(""),
                user.path("photos").asText(""),
                user.path("reviews").asText(""),
                user.path("elite_year").asText(""),
                comment.path("text").asText(""),
                comment.path("language").asText(""),
                feedback.path("useful").asText(""),
                feedback.path("funny").asText(""),
                feedback.path("cool").asText(""),
                photoCount,
                photoLinks,
                ownerReply,
                ownerReplyDate,
                ownerName,
                ownerRole
        );
    }

    /** Converts this DTO into a CSV row matching the Yelp history export columns. */
    public String[] toCsvRow() {
        return new String[]{
                reviewId,
                rating,
                date,
                userName,
                userId,
                userLink,
                userAddress,
                userFriends,
                userPhotos,
                userReviews,
                eliteYear,
                "Yelp",
                reviewText,
                reviewLanguage,
                useful,
                funny,
                cool,
                photoCount,
                photoLinks,
                ownerReply,
                ownerReplyDate,
                ownerName,
                ownerRole
        };
    }
}
