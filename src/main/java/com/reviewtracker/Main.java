package com.reviewtracker;

import com.reviewtracker.config.AppConfig;
import com.reviewtracker.google.GoogleCacheStore;
import com.reviewtracker.google.GoogleCsvExporter;
import com.reviewtracker.google.GoogleReviewClient;
import com.reviewtracker.google.GoogleReviewRunner;
import com.reviewtracker.serpapi.SerpApiHttp;
import com.reviewtracker.stats.ReviewStatsService;
import com.reviewtracker.util.CsvAppender;
import com.reviewtracker.util.SummaryWriter;
import com.reviewtracker.yelp.YelpCacheStore;
import com.reviewtracker.yelp.YelpCsvExporter;
import com.reviewtracker.yelp.YelpReviewClient;
import com.reviewtracker.yelp.YelpReviewRunner;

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

        String command = args[0].toLowerCase();

        if (command.equals("--help") || command.equals("-h")) {
            printUsage();
            return;
        }



        AppConfig config = null; // Değişkeni dışarıda tanımlıyoruz ki alt satırlardan da erişilebilsin
        
        try {
            config = AppConfig.fromEnvironment(); // Değeri içeride atıyoruz
        } catch (Exception e) {
            System.err.println("Error: Required environment variables are missing.");
            System.err.println("Please ensure SERPAPI_API_KEY and SERPAPI_PLACE_ID are set.");
            System.exit(1); // Programı hata durumuyla sonlandırıyoruz
        }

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
        System.out.println("SerpAPI Review Tracker");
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
