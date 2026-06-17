package com.reviewtracker.config;

/**
 * Central location for all runtime file and directory paths.
 * <p>
 * These paths point to local data produced when you run the CLI:
 * <ul>
 *   <li>{@link #CACHE_DIR} — JSON review caches used for deduplication</li>
 *   <li>{@link #HISTORY_DIR} — CSV exports appended on each run</li>
 *   <li>{@link #SUMMARY_DIR} — human-readable summary text files</li>
 * </ul>
 * All of these directories are gitignored; only source code lives in the repository.
 */
public final class RuntimePaths {

    /** Hidden directory for JSON review caches. */
    public static final String CACHE_DIR = ".cache";

    /** Google review cache inside {@link #CACHE_DIR}. */
    public static final String GOOGLE_CACHE = CACHE_DIR + "/google_reviews_cache.json";

    /** Yelp review cache inside {@link #CACHE_DIR}. */
    public static final String YELP_CACHE = CACHE_DIR + "/yelp_reviews_cache.json";

    /** Legacy Google cache path at repo root (migrated automatically on first run). */
    public static final String LEGACY_GOOGLE_CACHE = "google_reviews_cache.json";

    /** Legacy Yelp cache path at repo root (migrated automatically on first run). */
    public static final String LEGACY_YELP_CACHE = "yelp_reviews_cache.json";

    /** Directory for CSV history exports. */
    public static final String HISTORY_DIR = "history";

    /** Google reviews CSV inside {@link #HISTORY_DIR}. */
    public static final String GOOGLE_CSV = HISTORY_DIR + "/google_reviews.csv";

    /** Yelp reviews CSV inside {@link #HISTORY_DIR}. */
    public static final String YELP_CSV = HISTORY_DIR + "/yelp_reviews.csv";

    /** Directory for timestamped summary text files. */
    public static final String SUMMARY_DIR = "summaries";

    /** Filename prefix for Google summary files. */
    public static final String GOOGLE_SUMMARY_PREFIX = "summary_";

    /** Filename prefix for Yelp summary files. */
    public static final String YELP_SUMMARY_PREFIX = "yelp_summary_";

    private RuntimePaths() {
    }
}
