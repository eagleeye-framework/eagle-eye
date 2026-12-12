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
        var listener = new FeedListener(builder, properties, JsonMapper.builder().build());
        var query = "\"artificial intelligence\" AND Łódź +x&y=1";
        var request = AllNewsApiSearchRequest.builder().apiKey("ignored-request-key")
                .q(query).lang("en").country("us").max(10).content(false)
                .sortBy("publishedAt").aiEntityType("PERSON,LOC").build();

        var response = listener.feedsUpdate(request).block(Duration.ofSeconds(5));

        assertNotNull(response);
        assertEquals(10, response.articles().size());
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
                JsonMapper.builder().build());

        assertThrows(IllegalStateException.class, () -> listener.feedsUpdate(
                AllNewsApiSearchRequest.builder().q("technology").build()).block(Duration.ofSeconds(1)));
        assertNull(sent.get());
    }
}
