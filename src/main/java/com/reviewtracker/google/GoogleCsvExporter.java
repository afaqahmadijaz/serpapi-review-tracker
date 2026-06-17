package com.reviewtracker.google;

import com.fasterxml.jackson.databind.JsonNode;
import com.reviewtracker.config.RuntimePaths;
import com.reviewtracker.util.CsvAppender;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Appends newly fetched Google reviews to {@link RuntimePaths#GOOGLE_CSV}.
 * <p>
 * Only reviews from the current run are written so the CSV never gets duplicate rows.
 */
public final class GoogleCsvExporter {

    private static final String[] HEADERS = {
            "review_id", "rating", "date", "iso_date", "iso_date_of_last_edit",
            "user_name", "user_link", "contributor_id",
            "local_guide", "reviews_count", "photos_count",
            "source", "link", "review_text", "response_snippet", "response_iso_date"
    };

    private final CsvAppender csvAppender;
    private final Path csvPath;

    public GoogleCsvExporter(CsvAppender csvAppender) {
        this.csvAppender = csvAppender;
        this.csvPath = Path.of(RuntimePaths.GOOGLE_CSV);
    }

    /**
     * Appends new reviews to the Google CSV history file.
     *
     * @return number of rows written
     */
    public int append(List<JsonNode> newReviews) {
        if (newReviews == null || newReviews.isEmpty()) {
            System.out.println("No new Google reviews to append to CSV.");
            return 0;
        }

        List<String[]> rows = new ArrayList<>();
        for (JsonNode review : newReviews) {
            rows.add(GoogleReviewDto.fromJson(review).toCsvRow());
        }

        int written = csvAppender.appendRows(csvPath, HEADERS, rows);
        System.out.printf("Added %,d new Google reviews to %s%n", written, csvPath);
        return written;
    }
}
