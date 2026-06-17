package com.kababji;

import com.kababji.config.AppConfig;
import com.kababji.google.GoogleCacheStore;
import com.kababji.google.GoogleCsvExporter;
import com.kababji.google.GoogleReviewClient;
import com.kababji.google.GoogleReviewRunner;
import com.kababji.serpapi.SerpApiHttp;
import com.kababji.stats.ReviewStatsService;
import com.kababji.util.CsvAppender;
import com.kababji.util.SummaryWriter;
import com.kababji.yelp.YelpCacheStore;
import com.kababji.yelp.YelpCsvExporter;
import com.kababji.yelp.YelpReviewClient;
import com.kababji.yelp.YelpReviewRunner;

/**
 * Unified CLI entry point for the review analyzer.
 * <p>
 * Usage:
 * <pre>
 *   mvn exec:java -Dexec.args="google"
 *   mvn exec:java -Dexec.args="yelp"
 * </pre>
 * Environment variables are documented in {@link AppConfig}.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) throws InterruptedException {
        if (args.length == 0) {
            printUsage();
            System.exit(1);
        }

        AppConfig config = AppConfig.fromEnvironment();
        String command = args[0].toLowerCase();

        switch (command) {
            case "google" -> createGoogleRunner().run(config);
            case "yelp" -> createYelpRunner().run(config);
            default -> {
                System.err.println("Unknown command: " + command);
                printUsage();
                System.exit(1);
            }
        }
    }

    private static GoogleReviewRunner createGoogleRunner() {
        SerpApiHttp serpApiHttp = new SerpApiHttp();
        return new GoogleReviewRunner(
                new GoogleReviewClient(serpApiHttp),
                new GoogleCacheStore(serpApiHttp),
                new GoogleCsvExporter(new CsvAppender()),
                new ReviewStatsService(),
                new SummaryWriter()
        );
    }

    private static YelpReviewRunner createYelpRunner() {
        SerpApiHttp serpApiHttp = new SerpApiHttp();
        return new YelpReviewRunner(
                new YelpReviewClient(serpApiHttp),
                new YelpCacheStore(serpApiHttp),
                new YelpCsvExporter(new CsvAppender()),
                new ReviewStatsService(),
                new SummaryWriter()
        );
    }

    private static void printUsage() {
        System.out.println("Google Reviews Analyzer");
        System.out.println();
        System.out.println("Usage:");
        System.out.println("  mvn exec:java -Dexec.args=\"google\"   Fetch Google Maps reviews");
        System.out.println("  mvn exec:java -Dexec.args=\"yelp\"     Fetch Yelp reviews");
        System.out.println();
        System.out.println("Required env vars:");
        System.out.println("  SERPAPI_API_KEY");
        System.out.println("  SERPAPI_PLACE_ID      (google command)");
        System.out.println("  SERPAPI_YELP_PLACE_ID (yelp command)");
    }
}
