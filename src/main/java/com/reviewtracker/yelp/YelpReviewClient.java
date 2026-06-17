package com.reviewtracker.yelp;

import com.fasterxml.jackson.databind.JsonNode;
import com.reviewtracker.serpapi.SerpApiHttp;
import com.reviewtracker.util.EnvUtils;

import java.util.Set;

/**
 * Fetches Yelp reviews from SerpApi using offset-based pagination ({@code start} + {@code num}).
 */
public final class YelpReviewClient {

    private static final String SERPAPI_ENDPOINT = "https://serpapi.com/search.json";
    private static final int PAGE_SIZE = 49;
    private static final long PAGE_DELAY_MS = 1500;
    private static final int MAX_PAGES_PER_RUN = 100;

    private final SerpApiHttp serpApiHttp;

    public YelpReviewClient(SerpApiHttp serpApiHttp) {
        this.serpApiHttp = serpApiHttp;
    }

    /**
     * Fetches only reviews newer than the local cache.
     * Stops when a composite review ID already exists in {@code knownIds}.
     */
    public YelpFetchResult fetchIncremental(
            String apiKey,
            String placeId,
            String query,
            String ratingFilter,
            Set<String> knownIds
    ) throws InterruptedException {
        YelpFetchResult result = new YelpFetchResult();
        int start = 0;
        int pages = 0;
        boolean stop = false;

        while (!stop && pages < MAX_PAGES_PER_RUN) {
            JsonNode page = serpApiHttp.getJson(buildUrl(apiKey, placeId, query, ratingFilter, start));

            if (pages == 0) {
                result.businessInfo = readBusinessInfo(page);
            }

            JsonNode reviews = page.path("reviews");
            if (!reviews.isArray() || reviews.isEmpty()) {
                break;
            }

            for (JsonNode review : reviews) {
                String id = YelpReviewIds.fromReview(review);
                if (knownIds.contains(id)) {
                    stop = true;
                    break;
                }
                result.newReviews.add(review);
            }

            pages++;
            start += PAGE_SIZE;
            System.out.println("Fetched Yelp page " + pages + ". Next start: " + start);

            if (!stop) {
                Thread.sleep(PAGE_DELAY_MS);
            }
        }

        System.out.println("New Yelp reviews found: " + result.newReviews.size());
        return result;
    }

    /** Downloads every available Yelp review page when no local cache exists yet. */
    public YelpFetchResult fetchFullBackfill(
            String apiKey,
            String placeId,
            String query,
            String ratingFilter
    ) throws InterruptedException {
        YelpFetchResult result = new YelpFetchResult();
        int start = 0;
        int pages = 0;

        while (pages < MAX_PAGES_PER_RUN) {
            JsonNode page = serpApiHttp.getJson(buildUrl(apiKey, placeId, query, ratingFilter, start));

            if (pages == 0) {
                result.businessInfo = readBusinessInfo(page);
            }

            JsonNode reviews = page.path("reviews");
            if (!reviews.isArray() || reviews.isEmpty()) {
                break;
            }

            for (JsonNode review : reviews) {
                result.newReviews.add(review);
            }

            pages++;
            start += PAGE_SIZE;
            System.out.println("Fetched Yelp page " + pages + ". Next start: " + start);

            if (!page.path("serpapi_pagination").has("next")) {
                break;
            }

            Thread.sleep(PAGE_DELAY_MS);
        }

        System.out.println("Full Yelp backfill complete. Reviews fetched: " + result.newReviews.size());
        return result;
    }

    private String buildUrl(String apiKey, String placeId, String query, String ratingFilter, int start) {
        StringBuilder url = new StringBuilder(SERPAPI_ENDPOINT);
        url.append("?engine=yelp_reviews");
        url.append("&place_id=").append(EnvUtils.enc(placeId));
        url.append("&api_key=").append(EnvUtils.enc(apiKey));
        url.append("&output=json");
        url.append("&sortby=date_desc");
        url.append("&num=").append(PAGE_SIZE);
        url.append("&start=").append(start);

        if (query != null && !query.isBlank()) {
            url.append("&q=").append(EnvUtils.enc(query));
        }
        if (ratingFilter != null && !ratingFilter.isBlank()) {
            url.append("&rating=").append(EnvUtils.enc(ratingFilter));
        }

        return url.toString();
    }

    private YelpBusinessInfo readBusinessInfo(JsonNode root) {
        JsonNode info = root.path("search_information");
        if (!info.isObject()) {
            return null;
        }

        YelpBusinessInfo businessInfo = new YelpBusinessInfo();
        businessInfo.business = info.path("business").asText("");
        businessInfo.totalResults = info.path("total_results").asLong(0);
        return businessInfo;
    }
}
