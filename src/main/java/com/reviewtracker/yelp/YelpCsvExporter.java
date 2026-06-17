package com.reviewtracker.yelp;

import com.fasterxml.jackson.databind.JsonNode;
import com.reviewtracker.config.RuntimePaths;
import com.reviewtracker.util.CsvAppender;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Appends newly fetched Yelp reviews to {@link RuntimePaths#YELP_CSV}.
 */
public final class YelpCsvExporter {

    private static final String[] HEADERS = {
            "review_id", "rating", "date", "user_name", "user_id", "user_link",
            "user_address", "user_friends", "user_photos", "user_reviews", "elite_year",
            "source", "review_text", "review_language", "useful", "funny", "cool",
            "photo_count", "photo_links", "owner_reply", "owner_reply_date", "owner_name", "owner_role"
    };

    private final CsvAppender csvAppender;
    private final Path csvPath;

    public YelpCsvExporter(CsvAppender csvAppender) {
        this.csvAppender = csvAppender;
        this.csvPath = Path.of(RuntimePaths.YELP_CSV);
    }

    public int append(List<JsonNode> newReviews) {
        if (newReviews == null || newReviews.isEmpty()) {
            System.out.println("No new Yelp reviews to append.");
            return 0;
        }

        List<String[]> rows = new ArrayList<>();
        for (JsonNode review : newReviews) {
            rows.add(YelpReviewDto.fromJson(review).toCsvRow());
        }

        int written = csvAppender.appendRows(csvPath, HEADERS, rows);
        System.out.println("Added " + written + " Yelp reviews to " + csvPath);
        return written;
    }
}
