package com.reviewtracker.serpapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reviewtracker.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SerpApiHttpTest {

    private HttpClient mockHttpClient;
    private HttpResponse<String> mockHttpResponse;
    private SerpApiHttp serpApiHttp;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        mockHttpClient = mock(HttpClient.class);
        mockHttpResponse = mock(HttpResponse.class);
        
        serpApiHttp = new SerpApiHttp(mockHttpClient, new ObjectMapper());
    }

    @Test
    void getJson_returnsJson_whenHttp200AndSuccessStatus() throws Exception {
       
        String fakeJson = "{\"search_metadata\": {\"status\": \"Success\"}, \"data\": \"hello\"}";
        
        when(mockHttpResponse.statusCode()).thenReturn(200);
        when(mockHttpResponse.body()).thenReturn(fakeJson);
        
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(mockHttpResponse);

        JsonNode result = serpApiHttp.getJson("http://fake-url.com?api_key=123");

        assertNotNull(result);
        assertEquals("Success", result.path("search_metadata").path("status").asText());
    }

    @Test
    void getJson_throwsApiException_whenHttp404() throws Exception {
        when(mockHttpResponse.statusCode()).thenReturn(404);
        when(mockHttpResponse.body()).thenReturn("Not Found");
        when(mockHttpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(mockHttpResponse);

        
        ApiException exception = assertThrows(ApiException.class, () -> {
            serpApiHttp.getJson("http://fake-url.com?api_key=123");
        });

        
        assertTrue(exception.getMessage().contains("HTTP 404"));
    }
}