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
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * YelpReviewTracker
 * <p>
 * Purpose:
 * This class downloads Yelp reviews for Kababji Grill using the SerpAPI Yelp Reviews API.
 * <p>
 * What this file does:
 * 1. Calls the SerpAPI Yelp Reviews endpoint.
 * 2. Downloads Yelp reviews page by page.
 * 3. Saves all downloaded reviews into a local JSON cache file.
 * 4. Appends only new reviews into a Yelp specific CSV file.
 * 5. Creates a summary text file with rating counts, average rating, and projection data.
 * <p>
 * Important:
 * This file is separate from GoogleReviewTracker.
 * Google reviews should go into google_reviews.csv.
 * Yelp reviews should go into yelp_reviews.csv.
 * <p>
 * Yelp API note:
 * Google review data includes a direct review_id.
 * Yelp review data from SerpAPI does not include a simple review_id field.
 * Because of that, this file creates a custom ID using:
 * <p>
 * user_id + date + rating + first 80 characters of review text
 * <p>
 * This custom ID allows the program to detect duplicate Yelp reviews when the code is run again.
 */
public final class YelpReviewTracker {

    /*
     * SerpAPI endpoint for all searches.
     *
     * We use search.json instead of writing the full query inside the endpoint.
     * The actual Yelp engine, place_id, start, num, and other parameters are added
     * later inside the buildUrl method.
     */
    private static final String SERPAPI_ENDPOINT = "https://serpapi.com/search.json";

    /*
     * This is the local JSON cache file for Yelp reviews.
     *
     * The cache stores all Yelp reviews already downloaded.
     * This allows the next run to avoid downloading and writing duplicate reviews.
     */
    private static final String CACHE_PATH = "yelp_reviews_cache.json";

    /*
     * Folder where the CSV history files will be stored.
     *
     * The code will automatically create this folder if it does not already exist.
     */
    private static final String HISTORY_DIR = "history";

    /*
     * Folder where summary text files will be stored.
     *
     * The code will automatically create this folder if it does not already exist.
     */
    private static final String SUMMARY_DIR = "summaries";

    /*
     * Yelp specific CSV file.
     *
     * This keeps Yelp reviews separate from Google reviews.
     */
    private static final String HISTORY_CSV = HISTORY_DIR + "/yelp_reviews.csv";

    /*
     * Prefix used when creating summary files.
     *
     * Example output:
     * summaries/yelp_summary_2026-04-24_20-55-10.txt
     */
    private static final String SUMMARY_PREFIX = "yelp_summary_";

    /*
     * Yelp Reviews API returns up to 49 reviews per page.
     *
     * SerpAPI documentation says the maximum num value for Yelp Reviews is 49.
     */
    private static final int PAGE_SIZE = 49;

    /*
     * Safety limit for how many pages the program can fetch in one run.
     *
     * This prevents an accidental infinite loop if the API keeps returning pagination links.
     *
     * 100 pages x 49 reviews = up to 4,900 reviews in one run,
     * which is more than enough for this business right now.
     */
    private static final int MAX_PAGES_PER_RUN = 100;

    /*
     * Delay between page requests.
     *
     * This is not strictly required, but it is a polite delay so we are not sending
     * too many requests too quickly.
     */
    private static final long PAGE_DELAY_MS = 1500;

    /*
     * Jackson ObjectMapper.
     *
     * This is used to:
     * 1. Parse JSON returned by SerpAPI.
     * 2. Read the local cache file.
     * 3. Write updated JSON cache back to disk.
     */
    private static final ObjectMapper M = new ObjectMapper();

    /*
     * Java built in HTTP client.
     *
     * This sends GET requests to SerpAPI and receives JSON responses.
     */
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    /*
     * Private constructor because this class is only meant to be run as a utility.
     *
     * We do not need to create objects from this class.
     */
    private YelpReviewTracker() {
    }

    /**
     * Main program entry point.
     * <p>
     * This is what runs when you click the green Run button in IntelliJ.
     * <p>
     * Required environment variables:
     * SERPAPI_API_KEY
     * SERPAPI_YELP_PLACE_ID
     * <p>
     * Optional environment variables:
     * TARGET_AVG
     * PROJECTION_STAR
     * QUERY
     * YELP_RATING
     */
    public static void main(String[] args) throws Exception {

        /*
         * Read the SerpAPI key from environment variables.
         *
         * We do this instead of hard coding the API key into the Java file.
         * This is safer because API keys should not be stored directly in source code.
         */
        String apiKey = mustEnv("SERPAPI_API_KEY");

        /*
         * Read the Yelp place ID from environment variables.
         *
         * For Kababji Grill, your Yelp place ID is:
         * yPGzpDD5KWDvB6BiVwq9SA
         */
        String placeId = mustEnv("SERPAPI_YELP_PLACE_ID");

        /*
         * Target average is used only for the projection summary.
         *
         * Example:
         * If TARGET_AVG is 4.60, the summary will calculate how many future
         * 5 star reviews are needed to reach 4.60.
         *
         * If the environment variable is missing, it defaults to 4.60.
         */
        double target = parseDouble(System.getenv("TARGET_AVG"), 4.60);

        /*
         * Projection star means the expected rating of future reviews.
         *
         * Most commonly, we assume future positive reviews are 5 star reviews.
         *
         * If PROJECTION_STAR is missing, it defaults to 5.
         */
        int projectionStar = (int) parseDouble(System.getenv("PROJECTION_STAR"), 5);

        /*
         * Optional Yelp review search query.
         *
         * Example:
         * QUERY=gyro
         *
         * If this is set, SerpAPI will search within Yelp reviews for that word.
         * If it is empty, all reviews are fetched.
         */
        String query = Optional.ofNullable(System.getenv("QUERY")).orElse("").trim();

        /*
         * Optional Yelp rating filter.
         *
         * Example:
         * YELP_RATING=5
         * YELP_RATING=1
         * YELP_RATING=5,4,3
         *
         * If it is empty, all ratings are fetched.
         */
        String ratingFilter = Optional.ofNullable(System.getenv("YELP_RATING")).orElse("").trim();

        /*
         * Read the existing Yelp cache from disk.
         *
         * If this is the first time running the program, there will be no cache file.
         * In that case, readCache creates an empty cache.
         */
        Cache cache = readCache();

        /*
         * FetchResult will hold the new reviews downloaded in this run.
         *
         * It also holds business info from the API, such as:
         * business name and total Yelp results.
         */
        FetchResult result;

        /*
         * If the cache is empty, this means we have never downloaded Yelp reviews before.
         * So we do a full backfill and walk through all Yelp review pages.
         *
         * If the cache already has reviews, we do an incremental fetch.
         * Incremental fetch starts from newest reviews and stops when it sees
         * a review that already exists in the cache.
         */
        if (cache.knownIds.isEmpty()) {
            System.out.println("No Yelp cache found. Starting full Yelp backfill...");
            result = fetchFullBackfill(apiKey, placeId, query, ratingFilter);
        } else {
            System.out.println("Yelp cache found. Starting incremental Yelp fetch...");
            result = fetchIncremental(apiKey, placeId, query, ratingFilter, cache.knownIds);
        }

        /*
         * Merge the newly downloaded reviews into the cache.
         *
         * The merge method checks each review's custom Yelp ID.
         * If the ID is new, it adds the review.
         * If the ID already exists, it skips the review.
         */
        cache.merge(result);

        /*
         * Append only newly downloaded reviews to the Yelp CSV file.
         *
         * This prevents the CSV from getting duplicate rows every time the program runs.
         */
        appendToYelpCSV(result.newReviews);

        /*
         * If SerpAPI returned business information, store it inside the cache.
         *
         * This helps the summary know which business the data belongs to.
         */
        if (result.businessInfo != null) {
            cache.businessInfo = result.businessInfo;
        }

        /*
         * Save the updated Yelp cache back to yelp_reviews_cache.json.
         */
        writeCache(cache);

        /*
         * Compute rating statistics from the full local cache.
         *
         * This includes:
         * total reviews
         * average rating
         * count of 1 star reviews
         * count of 2 star reviews
         * count of 3 star reviews
         * count of 4 star reviews
         * count of 5 star reviews
         */
        Stats stats = computeStats(cache.reviews);

        /*
         * Build a readable summary text.
         */
        String summary = buildSummary(cache.businessInfo, stats, target, projectionStar);

        /*
         * Save the summary into the summaries folder.
         */
        String summaryPath = saveSummary(summary);

        System.out.println("Yelp summary saved: " + summaryPath);
    }

    /**
     * Fetches only new Yelp reviews.
     * <p>
     * How it works:
     * 1. Start from the newest Yelp reviews.
     * 2. Download page 1.
     * 3. Check each review.
     * 4. If the review is not in cache, add it to newReviews.
     * 5. If the review is already in cache, stop.
     * <p>
     * This is efficient because Yelp reviews are sorted newest first.
     */
    private static FetchResult fetchIncremental(
            String apiKey,
            String placeId,
            String query,
            String ratingFilter,
            Set<String> knownIds
    ) throws Exception {

        FetchResult result = new FetchResult();

        /*
         * Yelp pagination uses the start parameter.
         *
         * First page:
         * start=0
         *
         * Second page:
         * start=49
         *
         * Third page:
         * start=98
         */
        int start = 0;

        /*
         * Tracks how many pages we fetched in this run.
         */
        int pages = 0;

        /*
         * When stop becomes true, we stop fetching more pages.
         */
        boolean stop = false;

        while (!stop && pages < MAX_PAGES_PER_RUN) {

            /*
             * Build the Yelp Reviews API URL and download the JSON response.
             */
            JsonNode page = getJson(buildUrl(apiKey, placeId, query, ratingFilter, start));

            /*
             * Business info is available at the top level of the first page.
             *
             * We only need to read it once.
             */
            if (pages == 0) {
                result.businessInfo = readBusinessInfo(page);
            }

            /*
             * Get the reviews array from the JSON response.
             */
            JsonNode reviews = page.path("reviews");

            /*
             * If there are no reviews, there is nothing else to process.
             */
            if (!reviews.isArray() || reviews.isEmpty()) {
                break;
            }

            /*
             * Go through every review on the current page.
             */
            for (JsonNode review : reviews) {

                /*
                 * Create our custom Yelp review ID.
                 */
                String id = yelpReviewId(review);

                /*
                 * If this review is already in the cache, we stop.
                 *
                 * Because results are newest first, once we hit an old known review,
                 * the following reviews are also likely already known.
                 */
                if (knownIds.contains(id)) {
                    stop = true;
                    break;
                }

                /*
                 * This is a new review, so save it in this run's result list.
                 */
                result.newReviews.add(review);
            }

            pages++;
            start += PAGE_SIZE;

            System.out.println("Fetched Yelp page " + pages + ". Next start: " + start);

            /*
             * Pause before requesting the next page.
             */
            if (!stop) {
                Thread.sleep(PAGE_DELAY_MS);
            }
        }

        System.out.println("New Yelp reviews found: " + result.newReviews.size());

        return result;
    }

    /**
     * Fetches all Yelp reviews from the beginning.
     * <p>
     * This is used only when there is no local Yelp cache yet.
     * <p>
     * It walks page by page until:
     * 1. There are no more reviews.
     * 2. SerpAPI does not return a next pagination link.
     * 3. The safety page limit is reached.
     */
    private static FetchResult fetchFullBackfill(
            String apiKey,
            String placeId,
            String query,
            String ratingFilter
    ) throws Exception {

        FetchResult result = new FetchResult();

        int start = 0;
        int pages = 0;

        while (pages < MAX_PAGES_PER_RUN) {

            /*
             * Download one page of Yelp reviews.
             */
            JsonNode page = getJson(buildUrl(apiKey, placeId, query, ratingFilter, start));

            /*
             * Read business info from the first response only.
             */
            if (pages == 0) {
                result.businessInfo = readBusinessInfo(page);
            }

            /*
             * Extract reviews from the JSON.
             */
            JsonNode reviews = page.path("reviews");

            /*
             * If no reviews are returned, stop the backfill.
             */
            if (!reviews.isArray() || reviews.isEmpty()) {
                break;
            }

            /*
             * Add every review from this page to the result list.
             */
            for (JsonNode review : reviews) {
                result.newReviews.add(review);
            }

            pages++;
            start += PAGE_SIZE;

            System.out.println("Fetched Yelp page " + pages + ". Next start: " + start);

            /*
             * SerpAPI includes serpapi_pagination.next when there is another page.
             *
             * If there is no next link, we have reached the final page.
             */
            if (!page.path("serpapi_pagination").has("next")) {
                break;
            }

            Thread.sleep(PAGE_DELAY_MS);
        }

        System.out.println("Full Yelp backfill complete. Reviews fetched: " + result.newReviews.size());

        return result;
    }

    /**
     * Builds the final SerpAPI Yelp Reviews URL.
     * <p>
     * Example result:
     * https://serpapi.com/search.json?engine=yelp_reviews&place_id=...&api_key=...&sortby=date_desc&num=49&start=0
     */
    private static String buildUrl(
            String apiKey,
            String placeId,
            String query,
            String ratingFilter,
            int start
    ) {
        StringBuilder url = new StringBuilder(SERPAPI_ENDPOINT);

        /*
         * engine tells SerpAPI which API to use.
         */
        url.append("?engine=yelp_reviews");

        /*
         * place_id is the Yelp business ID.
         */
        url.append("&place_id=").append(enc(placeId));

        /*
         * api_key authenticates your SerpAPI account.
         */
        url.append("&api_key=").append(enc(apiKey));

        /*
         * Request JSON output.
         */
        url.append("&output=json");

        /*
         * Newest first makes incremental updates easier.
         */
        url.append("&sortby=date_desc");

        /*
         * Number of reviews per page.
         */
        url.append("&num=").append(PAGE_SIZE);

        /*
         * Pagination offset.
         */
        url.append("&start=").append(start);

        /*
         * Optional text search inside Yelp reviews.
         */
        if (query != null && !query.isBlank()) {
            url.append("&q=").append(enc(query));
        }

        /*
         * Optional rating filter.
         */
        if (ratingFilter != null && !ratingFilter.isBlank()) {
            url.append("&rating=").append(enc(ratingFilter));
        }

        return url.toString();
    }

    /**
     * Sends an HTTP GET request and parses the response as JSON.
     * <p>
     * This method also checks for SerpAPI errors.
     */
    private static JsonNode getJson(String url) throws IOException, InterruptedException {

        /*
         * Create the HTTP GET request.
         */
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).GET().build();

        /*
         * Send the request and receive the response body as a string.
         */
        HttpResponse<String> response = HTTP.send(
                request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
        );

        /*
         * If SerpAPI does not return HTTP 200, throw an error.
         */
        if (response.statusCode() != 200) {
            throw new IOException("HTTP error " + response.statusCode() + "\n" + response.body());
        }

        /*
         * Parse the JSON string into a Jackson JsonNode.
         */
        JsonNode root = M.readTree(response.body());

        /*
         * SerpAPI includes search_metadata.status.
         *
         * Successful responses should say Success.
         */
        String status = root.path("search_metadata").path("status").asText("");

        if (!status.isBlank() && !status.equalsIgnoreCase("Success")) {
            throw new IOException("SerpAPI status: " + status + "\n" + root.toPrettyString());
        }

        /*
         * If SerpAPI returns an error field, stop the program and show the message.
         */
        if (root.has("error")) {
            throw new IOException("SerpAPI error: " + root.path("error").asText());
        }

        return root;
    }

    /**
     * Creates a custom Yelp review ID.
     * <p>
     * Why this exists:
     * Yelp reviews from SerpAPI do not include a direct review_id field.
     * To avoid duplicates, we create our own ID from stable fields.
     * <p>
     * Fields used:
     * 1. Yelp user ID
     * 2. Review date
     * 3. Rating
     * 4. First 80 characters of the review text
     * <p>
     * This is not as perfect as a real review_id, but it works well for duplicate detection.
     */
    private static String yelpReviewId(JsonNode review) {
        String userId = review.path("user").path("user_id").asText("");
        String date = review.path("date").asText("");
        String rating = review.path("rating").asText("");
        String text = review.path("comment").path("text").asText("");

        /*
         * Use only the first 80 characters so the ID does not become too long.
         */
        String shortText = text.length() > 80 ? text.substring(0, 80) : text;

        return String.join("|", userId, date, rating, shortText);
    }

    /**
     * Appends new Yelp reviews to the Yelp CSV file.
     * <p>
     * Important:
     * This method only receives newReviews, not the full cache.
     * That prevents duplicate CSV rows across multiple runs.
     */
    private static void appendToYelpCSV(List<JsonNode> newReviews) {

        /*
         * If there are no new reviews, there is nothing to write.
         */
        if (newReviews == null || newReviews.isEmpty()) {
            System.out.println("No new Yelp reviews to append.");
            return;
        }

        /*
         * Make sure the history folder exists.
         */
        File dir = new File(HISTORY_DIR);

        if (!dir.exists()) {
            dir.mkdirs();
        }

        File csvFile = new File(HISTORY_CSV);

        /*
         * If the CSV does not exist yet, we need to write the header row.
         */
        boolean exists = csvFile.exists();

        try (PrintWriter writer = new PrintWriter(new java.io.FileWriter(csvFile, true), true)) {

            /*
             * CSV header row.
             *
             * These columns are based on the Yelp JSON structure.
             */
            if (!exists) {
                writer.println(String.join(",",
                        "review_id",
                        "rating",
                        "date",
                        "user_name",
                        "user_id",
                        "user_link",
                        "user_address",
                        "user_friends",
                        "user_photos",
                        "user_reviews",
                        "elite_year",
                        "source",
                        "review_text",
                        "review_language",
                        "useful",
                        "funny",
                        "cool",
                        "photo_count",
                        "photo_links",
                        "owner_reply",
                        "owner_reply_date",
                        "owner_name",
                        "owner_role"
                ));
            }

            /*
             * Write one CSV row per review.
             */
            for (JsonNode review : newReviews) {

                /*
                 * Get nested objects safely.
                 *
                 * path() does not crash if a field is missing.
                 * It returns an empty MissingNode instead.
                 */
                JsonNode user = review.path("user");
                JsonNode comment = review.path("comment");
                JsonNode feedback = review.path("feedback");

                /*
                 * Yelp reviews may include photos.
                 *
                 * We store:
                 * 1. Total photo count
                 * 2. All photo links separated by |
                 */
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

                /*
                 * Yelp reviews may include owner replies.
                 *
                 * Most reviews have either zero replies or one owner reply.
                 * This code captures the first owner reply when present.
                 */
                String ownerReply = "";
                String ownerReplyDate = "";
                String ownerName = "";
                String ownerRole = "";

                JsonNode ownerReplies = review.path("owner_replies");

                if (ownerReplies.isArray() && ownerReplies.size() > 0) {
                    JsonNode reply = ownerReplies.get(0);

                    ownerReply = reply.path("comment").asText("");
                    ownerReplyDate = reply.path("date").asText("");
                    ownerName = reply.path("owner").path("name").asText("");
                    ownerRole = reply.path("owner").path("role").asText("");
                }

                /*
                 * Convert the review JSON into a flat CSV row.
                 */
                String[] fields = {
                        yelpReviewId(review),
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
                        "Yelp",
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
                };

                /*
                 * Escape every field so commas, quotes, and new lines do not break the CSV.
                 */
                for (int i = 0; i < fields.length; i++) {
                    fields[i] = csv(fields[i]);
                }

                writer.println(String.join(",", fields));
            }

            System.out.println("Added " + newReviews.size() + " Yelp reviews to " + HISTORY_CSV);

        } catch (IOException e) {
            System.err.println("Failed to write Yelp CSV: " + e.getMessage());
        }
    }

    /**
     * Reads the Yelp cache from disk.
     * <p>
     * If the file does not exist, this method returns an empty cache.
     */
    private static Cache readCache() {
        File file = new File(CACHE_PATH);

        /*
         * First time running the program.
         */
        if (!file.exists()) {
            return new Cache(M.createArrayNode(), new HashSet<>(), null);
        }

        try {
            JsonNode root = M.readTree(file);

            /*
             * The cache file stores reviews under the reviews field.
             */
            ArrayNode reviews = (ArrayNode) root.path("reviews");

            /*
             * knownIds is used for quick duplicate checking.
             */
            Set<String> knownIds = new HashSet<>();

            for (JsonNode review : reviews) {
                knownIds.add(yelpReviewId(review));
            }

            /*
             * Read saved business info if it exists.
             */
            BusinessInfo businessInfo = null;
            JsonNode info = root.path("business_info");

            if (info.isObject()) {
                businessInfo = new BusinessInfo();
                businessInfo.business = info.path("business").asText("");
                businessInfo.totalResults = info.path("total_results").asLong(0);
            }

            return new Cache(reviews, knownIds, businessInfo);

        } catch (Exception e) {

            /*
             * If cache reading fails, start fresh instead of crashing.
             *
             * This may happen if the cache file is corrupted or manually edited incorrectly.
             */
            System.err.println("Could not read Yelp cache. Starting fresh. " + e.getMessage());
            return new Cache(M.createArrayNode(), new HashSet<>(), null);
        }
    }

    /**
     * Writes the updated Yelp cache back to disk.
     */
    private static void writeCache(Cache cache) throws IOException {
        var root = M.createObjectNode();

        /*
         * Save all cached Yelp reviews.
         */
        root.set("reviews", cache.reviews);

        /*
         * Save business info if available.
         */
        if (cache.businessInfo != null) {
            var businessInfoNode = M.createObjectNode();
            businessInfoNode.put("business", cache.businessInfo.business);
            businessInfoNode.put("total_results", cache.businessInfo.totalResults);
            root.set("business_info", businessInfoNode);
        }

        /*
         * Pretty print makes the JSON cache easier to read.
         */
        M.writerWithDefaultPrettyPrinter().writeValue(new File(CACHE_PATH), root);

        System.out.println("Yelp cache saved. Total cached Yelp reviews: " + cache.knownIds.size());
    }

    /**
     * Reads business level information from the SerpAPI response.
     * <p>
     * Example:
     * search_information.business = Kababji Grill
     * search_information.total_results = 255
     */
    private static BusinessInfo readBusinessInfo(JsonNode root) {
        JsonNode info = root.path("search_information");

        if (!info.isObject()) {
            return null;
        }

        BusinessInfo businessInfo = new BusinessInfo();
        businessInfo.business = info.path("business").asText("");
        businessInfo.totalResults = info.path("total_results").asLong(0);

        return businessInfo;
    }

    /**
     * Computes rating statistics from all cached Yelp reviews.
     */
    private static Stats computeStats(ArrayNode reviews) {
        Stats stats = new Stats();

        for (JsonNode review : reviews) {
            int rating = review.path("rating").asInt(0);

            /*
             * Only count valid star ratings.
             */
            if (rating >= 1 && rating <= 5) {
                stats.counts[rating]++;
                stats.totalCount++;
                stats.average += rating;
            }
        }

        /*
         * Convert total rating points into average rating.
         */
        if (stats.totalCount > 0) {
            stats.average = stats.average / stats.totalCount;
        }

        return stats;
    }

    /**
     * Builds the text summary that is saved into the summaries folder.
     */
    private static String buildSummary(BusinessInfo businessInfo, Stats stats, double target, int projectionStar) {
        StringBuilder sb = new StringBuilder();

        sb.append("Yelp Reviews Summary\n");
        sb.append("Generated at: ").append(LocalDateTime.now()).append("\n\n");

        if (businessInfo != null) {
            sb.append("Business: ").append(businessInfo.business).append("\n");
            sb.append("Total Yelp results reported by SerpAPI: ").append(businessInfo.totalResults).append("\n\n");
        }

        sb.append("Computed from local Yelp cache:\n");
        sb.append("Total cached reviews: ").append(stats.totalCount).append("\n");
        sb.append(String.format("Average rating: %.3f%n", stats.average));
        sb.append("1 star: ").append(stats.counts[1]).append("\n");
        sb.append("2 star: ").append(stats.counts[2]).append("\n");
        sb.append("3 star: ").append(stats.counts[3]).append("\n");
        sb.append("4 star: ").append(stats.counts[4]).append("\n");
        sb.append("5 star: ").append(stats.counts[5]).append("\n\n");

        /*
         * Calculate how many future reviews are needed to reach the target average.
         */
        long needed = neededReviews(stats.totalCount, stats.average, target, projectionStar);

        sb.append("Projection:\n");
        sb.append("Target average: ").append(target).append("\n");
        sb.append("Projection review star: ").append(projectionStar).append("\n");

        if (needed == 0) {
            sb.append("You are already at or above the target average.\n");
        } else if (needed == Long.MAX_VALUE) {
            sb.append("This target cannot be reached using only ")
                    .append(projectionStar)
                    .append(" star reviews.\n");
        } else {
            sb.append("Needed additional ")
                    .append(projectionStar)
                    .append(" star reviews: ")
                    .append(needed)
                    .append("\n");
        }

        return sb.toString();
    }

    /**
     * Calculates how many future reviews are needed to reach a target average.
     * <p>
     * Formula:
     * <p>
     * current total points = totalReviews * currentAverage
     * future total points = neededReviews * futureRating
     * <p>
     * We solve for neededReviews so that:
     * <p>
     * new average >= targetAverage
     */
    private static long neededReviews(long totalReviews, double currentAverage, double targetAverage, int futureRating) {
        if (targetAverage <= currentAverage) {
            return 0;
        }

        /*
         * If future reviews are not higher than the target,
         * they can never pull the average up to that target.
         */
        if (futureRating <= targetAverage) {
            return Long.MAX_VALUE;
        }

        return (long) Math.ceil(
                (totalReviews * (targetAverage - currentAverage)) / (futureRating - targetAverage)
        );
    }

    /**
     * Saves the summary text into a timestamped file.
     */
    private static String saveSummary(String content) throws IOException {
        File dir = new File(SUMMARY_DIR);

        if (!dir.exists()) {
            dir.mkdirs();
        }

        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
        String path = SUMMARY_DIR + "/" + SUMMARY_PREFIX + stamp + ".txt";

        try (PrintWriter writer = new PrintWriter(path, StandardCharsets.UTF_8)) {
            writer.println(content);
        }

        return path;
    }

    /**
     * Escapes a value for safe CSV output.
     * <p>
     * Why this matters:
     * Review text can contain commas, quotes, and line breaks.
     * Those can break a CSV file if not handled properly.
     * <p>
     * This method:
     * 1. Wraps every value in quotes.
     * 2. Escapes internal quotes.
     * 3. Replaces line breaks with spaces.
     */
    private static String csv(String value) {
        if (value == null) {
            value = "";
        }

        return "\"" + value
                .replace("\"", "\"\"")
                .replaceAll("[\\r\\n]+", " ")
                .trim() + "\"";
    }

    /**
     * URL encodes a value so it is safe inside a query string.
     * <p>
     * Example:
     * A space becomes +
     * Special characters are encoded safely.
     */
    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /**
     * Reads a required environment variable.
     * <p>
     * If the variable is missing, the program stops with a clear error message.
     */
    private static String mustEnv(String key) {
        String value = System.getenv(key);

        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required environment variable: " + key);
        }

        return value.trim();
    }

    /**
     * Parses a double from text.
     * <p>
     * If parsing fails, this returns the default value instead of crashing.
     */
    private static double parseDouble(String value, double defaultValue) {
        try {
            if (value == null || value.isBlank()) {
                return defaultValue;
            }

            return Double.parseDouble(value.trim());
        } catch (Exception e) {
            return defaultValue;
        }
    }

    /**
     * Simple object for business level information returned by SerpAPI.
     */
    private static final class BusinessInfo {
        String business;
        long totalResults;
    }

    /**
     * Cache object.
     * <p>
     * reviews:
     * Stores the full cached Yelp review JSON objects.
     * <p>
     * knownIds:
     * Stores custom Yelp review IDs for quick duplicate checking.
     * <p>
     * businessInfo:
     * Stores business name and total results.
     */
    private static final class Cache {
        ArrayNode reviews;
        Set<String> knownIds;
        BusinessInfo businessInfo;

        Cache(ArrayNode reviews, Set<String> knownIds, BusinessInfo businessInfo) {
            this.reviews = reviews;
            this.knownIds = knownIds;
            this.businessInfo = businessInfo;
        }

        /**
         * Adds new reviews into the cache while preventing duplicates.
         */
        void merge(FetchResult result) {
            for (JsonNode review : result.newReviews) {
                String id = yelpReviewId(review);

                if (!id.isBlank() && knownIds.add(id)) {
                    reviews.add(review);
                }
            }
        }
    }

    /**
     * Holds the result of one fetch operation.
     * <p>
     * newReviews:
     * Reviews downloaded in the current run.
     * <p>
     * businessInfo:
     * Business information returned by SerpAPI.
     */
    private static final class FetchResult {
        List<JsonNode> newReviews = new ArrayList<>();
        BusinessInfo businessInfo;
    }

    /**
     * Holds computed Yelp rating statistics.
     */
    private static final class Stats {
        long[] counts = new long[6];
        long totalCount;
        double average;
    }
}