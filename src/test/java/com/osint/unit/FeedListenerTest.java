package com.osint.unit;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import com.osint.allnewsapi.AllNewsApiProperties;
import com.osint.ingestion.FeedListener;
import com.osint.model.AllNewsApiSearchRequest;
import com.osint.model.FeedSearchRequest;
import com.osint.model.RequestedArea;
import com.osint.mapper.FeedMapper;
import com.osint.source.GeographicScope;
import com.osint.source.SourceChannel;
import org.mapstruct.factory.Mappers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class FeedListenerTest {
    @Test
    void buildsEncodedSearchUriUsingConfiguredKeyAndDecodesTheResponse() throws Exception {
        var sent = new AtomicReference<ClientRequest>();
        var json = Files.readString(Path.of("docs/examples/allnewsapi-news-search-response.json"));
        var builder = WebClient.builder().exchangeFunction(request -> {
            sent.set(request);
            return Mono.just(ClientResponse.create(HttpStatus.OK)
                    .header("Content-Type", "application/json").body(json).build());
        });
        var properties = new AllNewsApiProperties(URI.create("https://api.allnewsapi.com"), "test+key&x=1");
        var listener = new FeedListener(builder, properties, JsonMapper.builder().build(), Mappers.getMapper(FeedMapper.class));
        var query = "\"artificial intelligence\" AND Łódź +x&y=1";
        var request = AllNewsApiSearchRequest.builder().apiKey("ignored-request-key")
                .q(query).lang("en").country("us").max(10).content(false)
                .sortBy("publishedAt").aiEntityType("PERSON,LOC").build();

        var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "katowice");
        var response = listener.feedsUpdate(request, area).block(Duration.ofSeconds(5));

        assertNotNull(response);
        assertEquals(10, response.size());
        for (var entry : response) {
            assertEquals(area, entry.requestedArea());
            assertEquals(SourceChannel.API, entry.channel());
            assertNull(entry.id());
            assertNull(entry.publisherClassification());
            assertNotNull(entry.collectedAt());
            assertEquals(response.getFirst().collectedAt(), entry.collectedAt());
        }
        assertEquals("us", response.getFirst().article().country());
        assertEquals("https", sent.get().url().getScheme());
        assertEquals("api.allnewsapi.com", sent.get().url().getHost());
        assertEquals("/search", sent.get().url().getPath());
        Map<String, String> parameters = Arrays.stream(sent.get().url().getRawQuery().split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(pair -> pair[0],
                        pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
        assertEquals(properties.apiKey(), parameters.get("apikey"));
        assertEquals(query, parameters.get("q"));
        assertEquals("en", parameters.get("lang"));
        assertEquals("us", parameters.get("country"));
        assertEquals("10", parameters.get("max"));
        assertEquals("false", parameters.get("content"));
        assertEquals("publishedAt", parameters.get("sortby"));
        assertEquals("PERSON,LOC", parameters.get("ai_entity_type"));
        assertFalse(parameters.containsKey("city"));
        assertFalse(parameters.containsKey("requestedArea"));
        assertFalse(parameters.containsKey("page"));
        assertFalse(parameters.containsKey("apiKey"));
        assertFalse(properties.toString().contains(properties.apiKey()));
    }

    @Test
    void missingKeyFailsWithoutSendingARequestOrWaitingForRetry() {
        var sent = new AtomicReference<ClientRequest>();
        var builder = WebClient.builder().exchangeFunction(request -> {
            sent.set(request);
            return Mono.error(new AssertionError("No request should be sent"));
        });
        var listener = new FeedListener(builder,
                new AllNewsApiProperties(URI.create("https://api.allnewsapi.com"), ""),
                JsonMapper.builder().build(), Mappers.getMapper(FeedMapper.class));

        assertThrows(IllegalStateException.class, () -> listener.feedsUpdate(
                new FeedSearchRequest(null, "technology")).block(Duration.ofSeconds(1)));
        assertNull(sent.get());
    }
    @Test
    void ownRequestUsesKeywordSearchAndKeepsItsAreaInMappedItems() throws Exception {
        var sent = new AtomicReference<ClientRequest>();
        var json = Files.readString(Path.of("docs/examples/allnewsapi-news-search-response.json"));
        var builder = WebClient.builder().exchangeFunction(request -> {
            sent.set(request);
            return Mono.just(ClientResponse.create(HttpStatus.OK)
                    .header("Content-Type", "application/json").body(json).build());
        });
        var listener = new FeedListener(builder,
                new AllNewsApiProperties(URI.create("https://api.allnewsapi.com"), "test-key"),
                JsonMapper.builder().build(), Mappers.getMapper(FeedMapper.class));
        var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "katowice");
        var entries = listener.feedsUpdate(new FeedSearchRequest(area, "Katowice")).block(Duration.ofSeconds(5));
        assertNotNull(entries);
        assertEquals(10, entries.size());
        assertEquals(area, entries.getFirst().requestedArea());
        var query = URLDecoder.decode(sent.get().url().getRawQuery(), StandardCharsets.UTF_8);
        assertTrue(query.contains("q=Katowice"));
        assertTrue(query.contains("attributes=title,description,content"));
        assertFalse(query.contains("country="));
        assertFalse(query.contains("region="));
        assertFalse(query.contains("city="));
    }

}
