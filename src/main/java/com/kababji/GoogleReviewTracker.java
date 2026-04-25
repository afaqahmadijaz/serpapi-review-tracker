package com.kababji;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Google Maps Reviews tracker (SerpApi)
 * <p>
 * Features:
 * - Pulls reviews newest-first (sort_by=newestFirst)
 * - Optional text query filter (QUERY env var)
 * - Reads official average from place_info.rating and total count from place_info.reviews
 * - Caches ALL reviews locally (review_id-based) in reviews_cache.json
 * - Incremental: on subsequent runs, fetches only newest pages and stops at first known review_id
 * - Deduplicates by review_id
 * - Computes 1★–5★ distribution from the full cache
 * - Projects how many additional R★ reviews are needed to reach target T
 * <p>
 * Environment variables:
 * SERPAPI_API_KEY   (required)
 * SERPAPI_PLACE_ID  (required)
 * TARGET_AVG        (optional, default 4.60)
 * PROJECTION_STAR   (optional, default 5)
 * QUERY             (optional, default empty)
 */
public final class GoogleReviewTracker {

    private static final String SERPAPI_ENDPOINT = "https://serpapi.com/search?engine=google_maps_reviews";
    private static final String CACHE_PATH = "google_reviews_cache.json";
    private static final String SUMMARY_PREFIX = "summary_";
    private static final int PAGE_SIZE = 20;        // allowed after first page
    private static final long PAGE_DELAY_MS = 1500; // polite delay between page calls
    private static final int MAX_PAGES_PER_RUN = 250; // hard safety cap
    private static final String HISTORY_DIR = "history";
    private static final String SUMMARY_DIR = "summaries";
    private static final String HISTORY_CSV = HISTORY_DIR + "/google_reviews.csv";


    private static final ObjectMapper M = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private GoogleReviewTracker() {
    }

    public static void main(String[] args) throws Exception {

        final String apiKey = mustEnv("SERPAPI_API_KEY");
        final String placeId = mustEnv("SERPAPI_PLACE_ID");
        final double target = parseDouble(System.getenv("TARGET_AVG"), 4.60);
        final int projStar = (int) parseDouble(System.getenv("PROJECTION_STAR"), 5);
        final String query = Optional.ofNullable(System.getenv("QUERY")).orElse("").trim();
        final boolean forceFullBackfill = Boolean.parseBoolean(
                Optional.ofNullable(System.getenv("FORCE_FULL_BACKFILL")).orElse("false")
        );

        Cache cache = readCache();

        FetchResult fr;

        if (forceFullBackfill) {
            System.out.println("FORCE_FULL_BACKFILL=true. Rebuilding Google review cache from scratch.");
            cache = new Cache(M.createArrayNode(), new HashSet<>(), null);
            File csvFile = new File(HISTORY_CSV);

            if (csvFile.exists()) {
                boolean deleted = csvFile.delete();
                System.out.println("Deleted old Google CSV: " + deleted);
            }
            fr = fetchFullBackfillAllPages(apiKey, placeId, query);
        } else if (cache.knownIds.isEmpty()) {
            System.out.println("No Google cache found. Doing full backfill of all pages...");
            fr = fetchFullBackfillAllPages(apiKey, placeId, query);
        } else {
            System.out.println("Google cache exists. Doing incremental fetch...");
            fr = fetchIncrementalNewestFirst(apiKey, placeId, query, cache.knownIds);
        }

        cache.merge(fr);
        appendToHistoryCSV(fr.newReviews);
        Stats stats = computeStats(cache.reviews);
        PlaceInfo official = fr.placeInfo != null ? fr.placeInfo : cache.placeInfo;

        if (fr.placeInfo != null) {
            cache.placeInfo = fr.placeInfo;
        }
        writeCache(cache);
        String summary = buildSummary(official, stats, target, projStar);
        String path = saveSummary(summary);
        System.out.println("Summary saved: " + path);

        if (official != null && official.reviews > 0 && stats.totalCount < official.reviews) {
            System.out.println();
            System.out.println("WARNING:");
            System.out.println("Google says total reviews: " + official.reviews);
            System.out.println("Local cache has only: " + stats.totalCount);
            long missing = official.reviews - stats.totalCount;
            System.out.println("Google says total reviews: " + official.reviews);
            System.out.println("Local cache has: " + stats.totalCount);
            System.out.println("Difference: " + missing);
            System.out.println("The backfill reached the end of the available SerpAPI pagination.");
            System.out.println("This usually means Google’s displayed review count includes reviews that are not exposed through the paginated API results.");
            System.out.println("If QUERY is empty and the run reached an empty page, the local cache is likely as complete as SerpAPI can provide.");
        }

    }

    // ---------- History CSV ----------

    /**
     * Appends new reviews to history.csv (creating the file if needed).
     * Columns: review_id, rating, date, iso_date, iso_date_of_last_edit,
     * user_name, user_link, contributor_id, local_guide,
     * reviews_count, photos_count, source, link,
     * review_text, response_snippet, response_iso_date
     */
    private static void appendToHistoryCSV(List<JsonNode> newReviews) {
        if (newReviews == null || newReviews.isEmpty()) {
            System.out.println("No new reviews to append to history.csv");
            return;
        }

        File dir = new File(HISTORY_DIR);
        if (!dir.exists()) {
            dir.mkdirs(); // create /history folder if missing
        }

        File file = new File(HISTORY_CSV);
        boolean exists = file.exists();

        try (PrintWriter pw = new PrintWriter(new java.io.FileWriter(file, true), true)) {
            // Write header if file didn’t exist
            if (!exists) {
                pw.println(String.join(",",
                        "review_id", "rating", "date", "iso_date", "iso_date_of_last_edit",
                        "user_name", "user_link", "contributor_id",
                        "local_guide", "reviews_count", "photos_count",
                        "source", "link", "review_text", "response_snippet", "response_iso_date"
                ));
            }

            for (JsonNode r : newReviews) {
                String reviewId = safe(r, "review_id");
                String rating = safe(r, "rating");
                String date = safe(r, "date");
                String isoDate = safe(r, "iso_date");
                String isoEdit = safe(r, "iso_date_of_last_edit");
                String source = safe(r, "source");
                String link = safe(r, "link");

                JsonNode user = r.path("user");
                String userName = safe(user, "name");
                String userLink = safe(user, "link");
                String contributorId = safe(user, "contributor_id");
                String localGuide = String.valueOf(user.path("local_guide").asBoolean(false));
                String userReviews = safe(user, "reviews");
                String userPhotos = safe(user, "photos");

                // ✅ Extract written review (snippet or extracted_snippet)
                String reviewText;
                if (r.has("extracted_snippet") && r.path("extracted_snippet").has("original")) {
                    reviewText = safe(r.path("extracted_snippet"), "original");
                } else {
                    reviewText = safe(r, "snippet");
                }

                // ✅ Extract response details
                JsonNode responseNode = r.path("response");
                String responseSnippet = "";
                String responseIsoDate = "";
                if (responseNode != null && !responseNode.isMissingNode()) {
                    if (responseNode.has("extracted_snippet")) {
                        responseSnippet = safe(responseNode.path("extracted_snippet"), "original");
                    } else {
                        responseSnippet = safe(responseNode, "snippet");
                    }
                    responseIsoDate = safe(responseNode, "iso_date");
                }

                String[] fields = {
                        reviewId, rating, date, isoDate, isoEdit,
                        userName, userLink, contributorId,
                        localGuide, userReviews, userPhotos,
                        source, link, reviewText, responseSnippet, responseIsoDate
                };

                // Escape commas, quotes, and line breaks
                for (int i = 0; i < fields.length; i++) {
                    fields[i] = "\"" + fields[i].replace("\"", "\"\"")
                            .replaceAll("[\\r\\n]+", " ")
                            .trim() + "\"";
                }

                pw.println(String.join(",", fields));
            }

            System.out.printf("🗂 Added %,d new reviews to history.csv%n", newReviews.size());
        } catch (IOException e) {
            System.err.println("❌ Failed to write history.csv: " + e.getMessage());
        }
    }

    private static String safe(JsonNode n, String key) {
        if (n == null || n.isMissingNode() || n.isNull()) return "";
        JsonNode val = n.path(key);
        return val.isMissingNode() || val.isNull() ? "" : val.asText("");
    }

    // ---------- Models ----------

    private static final class PlaceInfo {
        String title;
        String address;
        double rating;  // official average
        long reviews;   // official total count
        String type;
    }

    private static final class Cache {
        // All reviews we’ve ever seen (deduped) as a simple ArrayNode of review objects
        ArrayNode reviews;
        // Fast lookup set of review_ids
        Set<String> knownIds;
        // Last snapshot of place info
        PlaceInfo placeInfo;

        Cache(ArrayNode reviews, Set<String> knownIds, PlaceInfo placeInfo) {
            this.reviews = reviews;
            this.knownIds = knownIds;
            this.placeInfo = placeInfo;
        }

        void merge(FetchResult fr) {
            for (JsonNode r : fr.newReviews) {
                String id = r.path("review_id").asText("");
                if (!id.isEmpty() && knownIds.add(id)) {
                    reviews.add(r);
                }
            }
        }
    }

    private static final class FetchResult {
        List<JsonNode> newReviews = new ArrayList<>();
        PlaceInfo placeInfo; // captured from first page only
    }

    private static final class Stats {
        long[] counts = new long[6]; // 1..5 used
        long totalCount;
        double weightedAvg; // average computed from cached reviews
    }

    // ---------- Fetch logic ----------

    /**
     * Newest-first incremental fetch:
     * - First request: includes sort_by=newestFirst (+ optional query).
     * - Then follows next_page_token with num=20.
     * - Stops when a known review_id appears (we've caught up).
     * - Also returns place_info from first page (official rating/total).
     */
    private static FetchResult fetchIncrementalNewestFirst(
            String apiKey,
            String placeId,
            String query,
            Set<String> knownIds
    ) throws Exception {
        FetchResult result = new FetchResult();

        String firstUrl = SERPAPI_ENDPOINT
                + "&place_id=" + enc(placeId)
                + "&api_key=" + enc(apiKey)
                + "&output=json"
                + "&sort_by=newestFirst";
        if (!query.isBlank()) {
            firstUrl += "&query=" + enc(query);
        }

        JsonNode first = getJson(firstUrl);
        // Capture place_info from FIRST page only
        result.placeInfo = readPlaceInfo(first);

        // Collect page-1 reviews
        boolean stop = collectAndCheckStop(first.path("reviews"), knownIds, result.newReviews);

        // Page through until we either hit known review_id or run out of pages
        String nextToken = first.path("serpapi_pagination").path("next_page_token").asText(null);
        int pages = 1;

        while (!stop && nextToken != null && !nextToken.isBlank() && pages < MAX_PAGES_PER_RUN) {
            Thread.sleep(PAGE_DELAY_MS);

            String pageUrl = SERPAPI_ENDPOINT
                    + "&place_id=" + enc(placeId)
                    + "&api_key=" + enc(apiKey)
                    + "&output=json"
                    + "&sort_by=newestFirst"
                    + "&next_page_token=" + enc(nextToken)
                    + "&num=" + PAGE_SIZE;

            if (!query.isBlank()) pageUrl += "&query=" + enc(query);

            JsonNode page = getJson(pageUrl);
            stop = collectAndCheckStop(page.path("reviews"), knownIds, result.newReviews);
            nextToken = page.path("serpapi_pagination").path("next_page_token").asText(null);
            System.out.println("🔍 next_page_token (page " + pages + "): " + nextToken);
            pages++;
        }

        System.out.printf("Fetched %d new review(s), pages walked: %d%n", result.newReviews.size(), pages);
        return result;
    }

    /**
     * Full backfill: fetches *all* reviews (all pages) newest-first until next_page_token runs out.
     * Used only once (first run) to build complete history.csv + cache.
     */
    private static FetchResult fetchFullBackfillAllPages(
            String apiKey,
            String placeId,
            String query
    ) throws Exception {
        FetchResult result = new FetchResult();

        String url = SERPAPI_ENDPOINT
                + "&place_id=" + enc(placeId)
                + "&api_key=" + enc(apiKey)
                + "&output=json"
                + "&sort_by=newestFirst";

        if (query != null && !query.isBlank()) {
            url += "&query=" + enc(query);
        }

        int pages = 0;

        while (!url.isBlank() && pages < MAX_PAGES_PER_RUN) {
            Thread.sleep(pages == 0 ? 0 : PAGE_DELAY_MS);

            JsonNode page = getJson(url);

            if (pages == 0) {
                result.placeInfo = readPlaceInfo(page);
            }

            JsonNode reviews = page.path("reviews");

            if (!reviews.isArray() || reviews.isEmpty()) {
                System.out.println("No reviews found on page " + (pages + 1) + ". Stopping.");
                break;
            }

            int addedThisPage = 0;

            for (JsonNode review : reviews) {
                result.newReviews.add(review);
                addedThisPage++;
            }

            pages++;

            String nextUrl = page.path("serpapi_pagination").path("next").asText("");

            if (nextUrl == null || nextUrl.isBlank()) {
                String nextToken = page.path("serpapi_pagination").path("next_page_token").asText("");

                if (nextToken == null || nextToken.isBlank()) {
                    System.out.println("No next page token after page " + pages + ". Stopping.");
                    break;
                }

                nextUrl = SERPAPI_ENDPOINT
                        + "&place_id=" + enc(placeId)
                        + "&api_key=" + enc(apiKey)
                        + "&output=json"
                        + "&sort_by=newestFirst"
                        + "&next_page_token=" + enc(nextToken)
                        + "&num=" + PAGE_SIZE;

                if (query != null && !query.isBlank()) {
                    nextUrl += "&query=" + enc(query);
                }
            } else {
                nextUrl = ensureApiKeyAndOutput(nextUrl, apiKey);
            }

            System.out.println("Fetched Google page " + pages
                    + ". Reviews on page: " + addedThisPage
                    + ". Total fetched so far: " + result.newReviews.size());

            url = nextUrl;
        }

        System.out.printf("Full Google backfill fetched %,d review(s) across %d page(s)%n",
                result.newReviews.size(), pages);

        return result;
    }

    /**
     * Adds page reviews (newest-first) to list until we see the first known review_id.
     * Returns true if we should stop (hit a known ID), false to continue.
     */
    private static boolean collectAndCheckStop(JsonNode reviewsNode, Set<String> knownIds, List<JsonNode> out) {
        if (!reviewsNode.isArray()) return false;
        for (JsonNode r : reviewsNode) {
            String id = r.path("review_id").asText("");
            if (id.isEmpty()) continue;
            if (knownIds.contains(id)) {
                // We've reached already-cached territory; stop paginating
                return true;
            }
            out.add(r);
        }
        return false;
    }

    // ---------- Stats & Projection ----------

    private static Stats computeStats(ArrayNode all) {
        Stats s = new Stats();
        for (JsonNode r : all) {
            int rating = r.path("rating").asInt(0);
            if (rating >= 1 && rating <= 5) {
                s.counts[rating]++;
                s.totalCount++;
                s.weightedAvg += rating;
            }
        }
        if (s.totalCount > 0) {
            s.weightedAvg /= s.totalCount;
        }
        return s;
    }

    /**
     * Projection formula using only R★ reviews:
     * (A*N + r*x) / (N + x) >= T  =>  x >= N*(T - A)/(r - T)
     * If r <= T, it’s impossible using only r-star reviews.
     */
    private static long neededReviews(long N, double A, double T, int r) {
        if (T <= A) return 0;
        if (r <= T) return Long.MAX_VALUE;
        return (long) Math.ceil((N * (T - A)) / (r - T));
    }

    // ---------- Cache ----------

    private static Cache readCache() {
        File f = new File(CACHE_PATH);
        if (!f.exists()) {
            return new Cache(M.createArrayNode(), new HashSet<>(), null);
        }
        try {
            JsonNode root = M.readTree(f);
            ArrayNode arr = (ArrayNode) root.path("reviews");
            if (arr == null) arr = M.createArrayNode();

            // rebuild knownIds
            Set<String> ids = new HashSet<>();
            for (JsonNode r : arr) {
                String id = r.path("review_id").asText("");
                if (!id.isEmpty()) ids.add(id);
            }

            PlaceInfo pi = null;
            JsonNode p = root.path("place_info");
            if (p.isObject()) {
                pi = new PlaceInfo();
                pi.title = p.path("title").asText(null);
                pi.address = p.path("address").asText(null);
                pi.rating = p.path("rating").asDouble(0.0);
                pi.reviews = p.path("reviews").asLong(0);
                pi.type = p.path("type").asText(null);
            }

            return new Cache(arr, ids, pi);
        } catch (Exception e) {
            System.err.println("Failed to read cache; starting fresh. " + e.getMessage());
            return new Cache(M.createArrayNode(), new HashSet<>(), null);
        }
    }

    private static void writeCache(Cache cache) throws IOException {
        var root = M.createObjectNode();
        root.set("reviews", cache.reviews);
        if (cache.placeInfo != null) {
            var p = M.createObjectNode();
            p.put("title", cache.placeInfo.title);
            p.put("address", cache.placeInfo.address);
            p.put("rating", cache.placeInfo.rating);
            p.put("reviews", cache.placeInfo.reviews);
            p.put("type", cache.placeInfo.type);
            root.set("place_info", p);
        }
        M.writerWithDefaultPrettyPrinter().writeValue(new File(CACHE_PATH), root);
        System.out.printf("📦 Cache saved: %,d total cached reviews%n", cache.knownIds.size());
    }

    // ---------- I/O helpers ----------

    private static JsonNode getJson(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).GET().build();
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() != 200) {
            throw new IOException("HTTP " + res.statusCode() + " for URL: " + url + "\n" + res.body());
        }
        JsonNode node = M.readTree(res.body());
        String status = node.path("search_metadata").path("status").asText("");
        if (!status.isBlank() && !"Success".equalsIgnoreCase(status)) {
            throw new IOException("SerpApi status: " + status);
        }
        return node;
    }

    private static PlaceInfo readPlaceInfo(JsonNode root) {
        JsonNode p = root.path("place_info");
        if (!p.isObject()) return null;
        PlaceInfo info = new PlaceInfo();
        info.title = p.path("title").asText(null);
        info.address = p.path("address").asText(null);
        info.rating = p.path("rating").asDouble(0.0);
        info.reviews = p.path("reviews").asLong(0);
        info.type = p.path("type").asText(null);
        return info;
    }

    private static String buildSummary(PlaceInfo official, Stats stats, double target, int r) {
        String now = LocalDateTime.now(ZoneOffset.UTC).toString();
        StringBuilder sb = new StringBuilder();
        sb.append("Google Maps Reviews Weekly Summary\n");
        sb.append("Generated at (UTC): ").append(now).append("\n\n");

        if (official != null) {
            sb.append("Official (Google) place info:\n");
            sb.append("Title   : ").append(official.title).append("\n");
            sb.append("Address : ").append(official.address).append("\n");
            sb.append(String.format("Rating  : %.2f (Google’s displayed average)\n", official.rating));
            sb.append(String.format("Reviews : %,d (Google’s total count)\n", official.reviews));
            sb.append("Type    : ").append(official.type).append("\n\n");
        }

        sb.append("Computed from cached dataset:\n");
        sb.append(String.format("Current average (full-cache): %.3f\n", stats.weightedAvg));
        sb.append(String.format("Total cached reviews        : %,d\n", stats.totalCount));
        sb.append(String.format("Counts -> 1★:%d  2★:%d  3★:%d  4★:%d  5★:%d\n\n",
                stats.counts[1], stats.counts[2], stats.counts[3], stats.counts[4], stats.counts[5]));

        // Projection: use cached N and cached average A (this is what we can model)
        long N = stats.totalCount;
        double A = stats.weightedAvg;
        String projection;
        if (target <= A) {
            projection = String.format("Already at or above target %.2f. No additional %d★ reviews required.", target, r);
        } else if (r <= target) {
            projection = String.format("It's not possible to reach %.2f using only %d★ reviews.", target, r);
        } else {
            long x = neededReviews(N, A, target, r);
            projection = String.format("You need approximately %,d additional %d★ reviews to reach %.2f.", x, r, target);
        }

        sb.append("Target Projection\n");
        sb.append(String.format("Target average: %.2f using %d★ reviews\n", target, r));
        sb.append(projection).append("\n");

        return sb.toString();
    }

    private static String saveSummary(String content) throws IOException {
        // Ensure the summaries directory exists
        File dir = new File(SUMMARY_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }

        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
        String name = SUMMARY_DIR + "/" + SUMMARY_PREFIX + stamp + ".txt";

        try (PrintWriter pw = new PrintWriter(name, StandardCharsets.UTF_8)) {
            pw.println(content);
        }

        return name;
    }

    // ---------- small utils ----------

    private static String mustEnv(String key) {
        String v = System.getenv(key);
        if (v == null || v.isBlank()) {
            throw new IllegalStateException("Missing required env var: " + key);
        }
        return v.trim();
    }

    private static double parseDouble(String s, double def) {
        try {
            return (s == null || s.isBlank()) ? def : Double.parseDouble(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String ensureApiKeyAndOutput(String url, String apiKey) {
        String updated = url;
        if (!updated.contains("api_key=")) {
            updated += updated.contains("?") ? "&api_key=" + enc(apiKey) : "?api_key=" + enc(apiKey);
        }
        if (!updated.contains("output=")) {
            updated += "&output=json";
        }
        return updated;
    }

}