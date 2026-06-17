package com.reviewtracker.serpapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reviewtracker.exception.ApiException;
import com.reviewtracker.util.EnvUtils;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

/**
 * Shared HTTP client for SerpAPI JSON requests.
 * <p>
 * Both Google Maps Reviews and Yelp Reviews engines return JSON with a
 * {@code search_metadata.status} field. This class performs the GET, checks HTTP status,
 * parses JSON, and validates the SerpAPI status in one place.
 */
public final class SerpApiHttp {

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public SerpApiHttp(HttpClient httpClient, ObjectMapper objectMapper) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    public SerpApiHttp() {
        this(HttpClient.newHttpClient(), new ObjectMapper());
    }

    /**
     * Sends a GET request and returns the parsed JSON root node.
     *
     * @param url fully built SerpAPI URL including api_key
     * @throws ApiException when HTTP fails, SerpAPI reports an error, or JSON parsing fails
     */
    public JsonNode getJson(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).GET().build();
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            if (response.statusCode() != 200) {
                throw new ApiException("HTTP " + response.statusCode() + " for URL: " + redact(url) + "\n" + response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());
            validateSerpApiStatus(root);

            if (root.has("error")) {
                throw new ApiException("SerpAPI error: " + root.path("error").asText());
            }

            return root;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException("SerpAPI request interrupted for URL: " + redact(url), e);
        } catch (IOException e) {
            throw new ApiException("SerpAPI request failed for URL: " + redact(url), e);
        }
    }

    private void validateSerpApiStatus(JsonNode root) {
        String status = root.path("search_metadata").path("status").asText("");
        if (!status.isBlank() && !"Success".equalsIgnoreCase(status)) {
            throw new ApiException("SerpAPI status: " + status);
        }
    }

    /**
     * Ensures a pagination {@code next} URL contains {@code api_key} and {@code output=json}.
     * SerpAPI sometimes returns next links without those query parameters.
     */
    public String ensureApiKeyAndOutput(String url, String apiKey) {
        String updated = url;
        if (!updated.contains("api_key=")) {
            updated += updated.contains("?") ? "&api_key=" + EnvUtils.enc(apiKey) : "?api_key=" + EnvUtils.enc(apiKey);
        }
        if (!updated.contains("output=")) {
            updated += "&output=json";
        }
        return updated;
    }

    public ObjectMapper objectMapper() {
        return objectMapper;
    }

    private static String redact(String url) {
        return url.replaceAll("api_key=[^&]+", "api_key=REDACTED");
    }
}
