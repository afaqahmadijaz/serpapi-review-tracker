package com.reviewtracker.yelp;

import com.reviewtracker.config.AppConfig;
import com.reviewtracker.config.RuntimePaths;
import com.reviewtracker.stats.ReviewStats;
import com.reviewtracker.stats.ReviewStatsService;
import com.reviewtracker.util.SummaryWriter;

import java.time.LocalDateTime;

/**
 * Orchestrates the full Yelp review pipeline:
 * load cache → fetch → merge → CSV → stats → summary.
 */
public final class YelpReviewRunner {

    private final YelpReviewClient reviewClient;
    private final YelpCacheStore cacheStore;
    private final YelpCsvExporter csvExporter;
    private final ReviewStatsService statsService;
    private final SummaryWriter summaryWriter;

    public YelpReviewRunner(
            YelpReviewClient reviewClient,
            YelpCacheStore cacheStore,
            YelpCsvExporter csvExporter,
            ReviewStatsService statsService,
            SummaryWriter summaryWriter
    ) {
        this.reviewClient = reviewClient;
        this.cacheStore = cacheStore;
        this.csvExporter = csvExporter;
        this.statsService = statsService;
        this.summaryWriter = summaryWriter;
    }

    public void run(AppConfig config) throws InterruptedException {
        config.requireYelp();

        YelpCacheStore.Cache cache = cacheStore.read();
        YelpFetchResult fetchResult;

        if (cache.knownIds.isEmpty()) {
            System.out.println("No Yelp cache found. Starting full Yelp backfill...");
            fetchResult = reviewClient.fetchFullBackfill(
                    config.serpApiKey(),
                    config.yelpPlaceId(),
                    config.query(),
                    config.yelpRating()
            );
        } else {
            System.out.println("Yelp cache found. Starting incremental Yelp fetch...");
            fetchResult = reviewClient.fetchIncremental(
                    config.serpApiKey(),
                    config.yelpPlaceId(),
                    config.query(),
                    config.yelpRating(),
                    cache.knownIds
            );
        }

        cache.merge(fetchResult);
        csvExporter.append(fetchResult.newReviews);

        if (fetchResult.businessInfo != null) {
            cache.businessInfo = fetchResult.businessInfo;
        }

        cacheStore.write(cache);

        ReviewStats stats = statsService.computeStats(cache.reviews);
        String summary = buildSummary(cache.businessInfo, stats, config.targetAvg(), config.projectionStar());
        String summaryPath = summaryWriter.save(RuntimePaths.YELP_SUMMARY_PREFIX, summary);
        System.out.println("Yelp summary saved: " + summaryPath);
    }

    private String buildSummary(YelpBusinessInfo businessInfo, ReviewStats stats, double target, int projectionStar) {
        StringBuilder sb = new StringBuilder();
        sb.append("Yelp Reviews Summary\n");
        sb.append("Generated at: ").append(LocalDateTime.now()).append("\n\n");

        if (businessInfo != null) {
            sb.append("Business: ").append(businessInfo.business).append("\n");
            sb.append("Total Yelp results reported by SerpAPI: ").append(businessInfo.totalResults).append("\n\n");
        }

        sb.append("Computed from local Yelp cache:\n");
        sb.append("Total cached reviews: ").append(stats.totalCount()).append("\n");
        sb.append(String.format("Average rating: %.3f%n", stats.average()));
        sb.append("1 star: ").append(stats.counts()[1]).append("\n");
        sb.append("2 star: ").append(stats.counts()[2]).append("\n");
        sb.append("3 star: ").append(stats.counts()[3]).append("\n");
        sb.append("4 star: ").append(stats.counts()[4]).append("\n");
        sb.append("5 star: ").append(stats.counts()[5]).append("\n\n");

        long needed = statsService.neededReviews(stats.totalCount(), stats.average(), target, projectionStar);
        sb.append("Projection:\n");
        sb.append("Target average: ").append(target).append("\n");
        sb.append("Projection review star: ").append(projectionStar).append("\n");
        sb.append(statsService.formatProjection(needed, target, projectionStar)).append("\n");

        return sb.toString();
    }
}
