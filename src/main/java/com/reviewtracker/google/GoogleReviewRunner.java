package com.reviewtracker.google;

import com.reviewtracker.config.AppConfig;
import com.reviewtracker.config.RuntimePaths;
import com.reviewtracker.stats.ReviewStats;
import com.reviewtracker.stats.ReviewStatsService;
import com.reviewtracker.util.SummaryWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Orchestrates the full Google review pipeline:
 * load cache → fetch (incremental or full) → merge → CSV → stats → summary.
 * <p>
 * This class replaces the original {@code GoogleReviewTracker.main} workflow.
 */
public final class GoogleReviewRunner {

    private final GoogleReviewClient reviewClient;
    private final GoogleCacheStore cacheStore;
    private final GoogleCsvExporter csvExporter;
    private final ReviewStatsService statsService;
    private final SummaryWriter summaryWriter;

    public GoogleReviewRunner(
            GoogleReviewClient reviewClient,
            GoogleCacheStore cacheStore,
            GoogleCsvExporter csvExporter,
            ReviewStatsService statsService,
            SummaryWriter summaryWriter
    ) {
        this.reviewClient = reviewClient;
        this.cacheStore = cacheStore;
        this.csvExporter = csvExporter;
        this.statsService = statsService;
        this.summaryWriter = summaryWriter;
    }

    /**
     * Runs the Google tracker using values from {@link AppConfig}.
     */
    public void run(AppConfig config) throws InterruptedException {
        config.requireGoogle();

        GoogleCacheStore.Cache cache = cacheStore.read();
        GoogleFetchResult fetchResult;

        if (config.forceFullBackfill()) {
            System.out.println("FORCE_FULL_BACKFILL=true. Rebuilding Google review cache from scratch.");
            cache = cacheStore.emptyCache();
            deleteGoogleCsvIfPresent();
            fetchResult = reviewClient.fetchFullBackfill(config.serpApiKey(), config.googlePlaceId(), config.query());
        } else if (cache.knownIds.isEmpty()) {
            System.out.println("No Google cache found. Doing full backfill of all pages...");
            fetchResult = reviewClient.fetchFullBackfill(config.serpApiKey(), config.googlePlaceId(), config.query());
        } else {
            System.out.println("Google cache exists. Doing incremental fetch...");
            fetchResult = reviewClient.fetchIncremental(
                    config.serpApiKey(),
                    config.googlePlaceId(),
                    config.query(),
                    cache.knownIds
            );
        }

        cache.merge(fetchResult);
        csvExporter.append(fetchResult.newReviews);

        ReviewStats stats = statsService.computeStats(cache.reviews);
        GooglePlaceInfo official = fetchResult.placeInfo != null ? fetchResult.placeInfo : cache.placeInfo;

        if (fetchResult.placeInfo != null) {
            cache.placeInfo = fetchResult.placeInfo;
        }

        cacheStore.write(cache);

        String summary = buildSummary(official, stats, config.targetAvg(), config.projectionStar());
        String summaryPath = summaryWriter.save(RuntimePaths.GOOGLE_SUMMARY_PREFIX, summary);
        System.out.println("Summary saved: " + summaryPath);

        printCacheWarningIfNeeded(official, stats);
    }

    private void deleteGoogleCsvIfPresent() {
        try {
            Path csvPath = Path.of(RuntimePaths.GOOGLE_CSV);
            if (Files.exists(csvPath)) {
                boolean deleted = Files.deleteIfExists(csvPath);
                System.out.println("Deleted old Google CSV: " + deleted);
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to delete Google CSV before full backfill", e);
        }
    }

    private void printCacheWarningIfNeeded(GooglePlaceInfo official, ReviewStats stats) {
        if (official == null || official.reviews <= 0 || stats.totalCount() >= official.reviews) {
            return;
        }

        long missing = official.reviews - stats.totalCount();
        System.out.println();
        System.out.println("WARNING:");
        System.out.println("Google says total reviews: " + official.reviews);
        System.out.println("Local cache has: " + stats.totalCount());
        System.out.println("Difference: " + missing);
        System.out.println("The backfill reached the end of the available SerpAPI pagination.");
        System.out.println("This usually means Google's displayed review count includes reviews "
                + "that are not exposed through the paginated API results.");
        System.out.println("If QUERY is empty and the run reached an empty page, "
                + "the local cache is likely as complete as SerpAPI can provide.");
    }

    private String buildSummary(GooglePlaceInfo official, ReviewStats stats, double target, int projectionStar) {
        String now = LocalDateTime.now(ZoneOffset.UTC).toString();
        StringBuilder sb = new StringBuilder();

        sb.append("Google Maps Reviews Weekly Summary\n");
        sb.append("Generated at (UTC): ").append(now).append("\n\n");

        if (official != null) {
            sb.append("Official (Google) place info:\n");
            sb.append("Title   : ").append(official.title).append("\n");
            sb.append("Address : ").append(official.address).append("\n");
            sb.append(String.format("Rating  : %.2f (Google's displayed average)%n", official.rating));
            sb.append(String.format("Reviews : %,d (Google's total count)%n", official.reviews));
            sb.append("Type    : ").append(official.type).append("\n\n");
        }

        sb.append("Computed from cached dataset:\n");
        sb.append(String.format("Current average (full-cache): %.3f%n", stats.average()));
        sb.append(String.format("Total cached reviews        : %,d%n", stats.totalCount()));
        sb.append(String.format(
                "Counts -> 1:%d  2:%d  3:%d  4:%d  5:%d%n%n",
                stats.counts()[1], stats.counts()[2], stats.counts()[3], stats.counts()[4], stats.counts()[5]
        ));

        long needed = statsService.neededReviews(
                stats.totalCount(),
                stats.average(),
                target,
                projectionStar
        );

        sb.append("Target Projection\n");
        sb.append(String.format("Target average: %.2f using %d-star reviews%n", target, projectionStar));
        sb.append(statsService.formatProjection(needed, target, projectionStar)).append("\n");

        return sb.toString();
    }
}
