package com.reviewtracker.google;

import com.fasterxml.jackson.databind.JsonNode;
import com.reviewtracker.serpapi.SerpApiHttp;
import com.reviewtracker.util.EnvUtils;

import java.util.List;
import java.util.Set;

/**
 * Fetches Google Maps reviews from SerpApi using token-based pagination.
 * <p>
 * Google uses {@code next_page_token} (and sometimes a full {@code next} URL) to page through reviews.
 * Incremental mode stops as soon as a known {@code review_id} from the local cache is seen.
 */
public final class GoogleReviewClient {

    private static final String SERPAPI_ENDPOINT = "https://serpapi.com/search?engine=google_maps_reviews";
    private static final int PAGE_SIZE = 20;
    private static final long PAGE_DELAY_MS = 1500;
    private static final int MAX_PAGES_PER_RUN = 250;

    private final SerpApiHttp serpApiHttp;

    public GoogleReviewClient(SerpApiHttp serpApiHttp) {
        this.serpApiHttp = serpApiHttp;
    }

    /**
     * Fetches only reviews newer than what is already cached.
     * Stops at the first known {@code review_id} because results are sorted newest-first.
     */
    public GoogleFetchResult fetchIncremental(String apiKey, String placeId, String query, Set<String> knownIds)
            throws InterruptedException {
        GoogleFetchResult result = new GoogleFetchResult();

        String firstUrl = baseUrl(apiKey, placeId, query) + "&sort_by=newestFirst";
        JsonNode firstPage = serpApiHttp.getJson(firstUrl);
        result.placeInfo = readPlaceInfo(firstPage);

        boolean stop = collectAndCheckStop(firstPage.path("reviews"), knownIds, result.newReviews);

        String nextToken = firstPage.path("serpapi_pagination").path("next_page_token").asText(null);
        int pages = 1;

        while (!stop && nextToken != null && !nextToken.isBlank() && pages < MAX_PAGES_PER_RUN) {
            Thread.sleep(PAGE_DELAY_MS);

            String pageUrl = baseUrl(apiKey, placeId, query)
                    + "&sort_by=newestFirst"
                    + "&next_page_token=" + EnvUtils.enc(nextToken)
                    + "&num=" + PAGE_SIZE;

            JsonNode page = serpApiHttp.getJson(pageUrl);
            stop = collectAndCheckStop(page.path("reviews"), knownIds, result.newReviews);
            nextToken = page.path("serpapi_pagination").path("next_page_token").asText(null);
            System.out.println("next_page_token (page " + pages + "): " + nextToken);
            pages++;
        }

        System.out.printf("Fetched %d new Google review(s), pages walked: %d%n", result.newReviews.size(), pages);
        return result;
    }

    /**
     * Downloads every available review page. Used on first run or when {@code FORCE_FULL_BACKFILL=true}.
     */
    public GoogleFetchResult fetchFullBackfill(String apiKey, String placeId, String query)
            throws InterruptedException {
        GoogleFetchResult result = new GoogleFetchResult();

        String url = baseUrl(apiKey, placeId, query) + "&sort_by=newestFirst";
        int pages = 0;

        while (!url.isBlank() && pages < MAX_PAGES_PER_RUN) {
            Thread.sleep(pages == 0 ? 0 : PAGE_DELAY_MS);

            JsonNode page = serpApiHttp.getJson(url);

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

                nextUrl = baseUrl(apiKey, placeId, query)
                        + "&sort_by=newestFirst"
                        + "&next_page_token=" + EnvUtils.enc(nextToken)
                        + "&num=" + PAGE_SIZE;
                if (!query.isBlank()) {
                    nextUrl += "&query=" + EnvUtils.enc(query);
                }
            } else {
                nextUrl = serpApiHttp.ensureApiKeyAndOutput(nextUrl, apiKey);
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

    private String baseUrl(String apiKey, String placeId, String query) {
        String url = SERPAPI_ENDPOINT
                + "&place_id=" + EnvUtils.enc(placeId)
                + "&api_key=" + EnvUtils.enc(apiKey)
                + "&output=json";
        if (query != null && !query.isBlank()) {
            url += "&query=" + EnvUtils.enc(query);
        }
        return url;
    }

    /**
     * Adds page reviews to the output list until a known ID is encountered.
     *
     * @return true when pagination should stop because an existing review was found
     */
    private boolean collectAndCheckStop(JsonNode reviewsNode, Set<String> knownIds, List<JsonNode> out) {
        if (!reviewsNode.isArray()) {
            return false;
        }

        for (JsonNode review : reviewsNode) {
            String id = review.path("review_id").asText("");
            if (id.isEmpty()) {
                continue;
            }
            if (knownIds.contains(id)) {
                return true;
            }
            out.add(review);
        }
        return false;
    }

    private GooglePlaceInfo readPlaceInfo(JsonNode root) {
        JsonNode placeNode = root.path("place_info");
        if (!placeNode.isObject()) {
            return null;
        }

        GooglePlaceInfo info = new GooglePlaceInfo();
        info.title = placeNode.path("title").asText(null);
        info.address = placeNode.path("address").asText(null);
        info.rating = placeNode.path("rating").asDouble(0.0);
        info.reviews = placeNode.path("reviews").asLong(0);
        info.type = placeNode.path("type").asText(null);
        return info;
    }
}
