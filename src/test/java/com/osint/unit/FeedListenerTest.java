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
import com.osint.source.PublisherClassification;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.service.FeedService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.mapstruct.factory.Mappers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpHeaders;
import java.io.IOException;
import javax.net.ssl.SSLHandshakeException;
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
        var listener = new FeedListener(builder, properties, JsonMapper.builder().build(), Mappers.getMapper(FeedMapper.class), storingService());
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
            assertNotNull(entry.id());
            assertEquals(PublisherClassification.OFFICIAL, entry.publisherClassification());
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
                JsonMapper.builder().build(), Mappers.getMapper(FeedMapper.class), storingService());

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
                JsonMapper.builder().build(), Mappers.getMapper(FeedMapper.class), storingService());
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

    @Test
    void waitsForPersistenceBeforeCompleting() {
        var started = new AtomicBoolean();
        var gate = Sinks.<Void>one();
        var listener = listener(service(entries -> Flux.defer(() -> {
            started.set(true);
            return gate.asMono().thenMany(Flux.fromIterable(entries));
        })), new AtomicInteger());
        var result = listener.feedsUpdate(new FeedSearchRequest(null, "Katowice"));
        assertFalse(started.get());
        var future = result.toFuture();
        assertTrue(started.get());
        assertFalse(future.isDone());
        assertEquals(Sinks.EmitResult.OK, gate.tryEmitEmpty());
        assertEquals(1, future.join().size());
    }

    @Test
    void persistenceFailurePropagatesWithoutRefetchOrRetry() {
        var calls = new AtomicInteger();
        var failure = new IllegalStateException("Mongo unavailable");
        var listener = listener(service(entries -> Flux.error(failure)), calls);
        var thrown = assertThrows(IllegalStateException.class, () -> listener.feedsUpdate(
                new FeedSearchRequest(null, "Katowice")).block(Duration.ofSeconds(1)));
        assertSame(failure, thrown);
        assertEquals(1, calls.get());
    }

    @Test
    void permanentHttpFailuresAreNotRetried() {
        for (int status : List.of(400, 401, 403, 404, 422, 429, 501, 505)) {
            var calls = new AtomicInteger();
            var listener = httpListener(request -> {
                calls.incrementAndGet();
                return Mono.just(ClientResponse.create(org.springframework.http.HttpStatusCode.valueOf(status)).build());
            });
            StepVerifier.create(listener.feedsUpdate(new FeedSearchRequest(null, "Katowice")))
                    .expectErrorMatches(error -> error instanceof WebClientResponseException response
                            && response.getStatusCode().value() == status)
                    .verify(Duration.ofSeconds(2));
            assertEquals(1, calls.get());
        }
    }

    @Test
    void transientHttpFailuresRetryOnceAndCanRecover() {
        for (int status : List.of(408, 500, 502, 503, 504)) {
            var calls = new AtomicInteger();
            StepVerifier.withVirtualTime(() -> httpListener(request -> calls.incrementAndGet() == 1
                    ? Mono.just(ClientResponse.create(org.springframework.http.HttpStatusCode.valueOf(status)).build())
                    : Mono.just(ClientResponse.create(HttpStatus.OK).header("Content-Type", "application/json")
                            .body("{\"articles\":[]}").build()))
                    .feedsUpdate(new FeedSearchRequest(null, "Katowice")))
                    .thenAwait(Duration.ofSeconds(101))
                    .expectNextMatches(List::isEmpty).expectComplete().verify(Duration.ofSeconds(2));
            assertEquals(2, calls.get());
        }
    }

    @Test
    void exhaustedRetryReturnsTheOriginalHttpFailure() {
        var calls = new AtomicInteger();
        StepVerifier.withVirtualTime(() -> httpListener(request -> {
            calls.incrementAndGet();
            return Mono.just(ClientResponse.create(HttpStatus.SERVICE_UNAVAILABLE).build());
        }).feedsUpdate(new FeedSearchRequest(null, "Katowice")))
                .thenAwait(Duration.ofSeconds(101))
                .expectErrorMatches(error -> error instanceof WebClientResponseException response
                        && response.getStatusCode().value() == 503).verify(Duration.ofSeconds(2));
        assertEquals(2, calls.get());
    }

    @Test
    void networkIoFailureRetriesButTlsAndDecodeFailuresDoNot() {
        var calls = new AtomicInteger();
        StepVerifier.withVirtualTime(() -> httpListener(request -> {
            calls.incrementAndGet();
            return Mono.error(new WebClientRequestException(new IOException("connection reset"),
                    HttpMethod.GET, URI.create("https://example.test/search"), HttpHeaders.EMPTY));
        }).feedsUpdate(new FeedSearchRequest(null, "Katowice")))
                .thenAwait(Duration.ofSeconds(101)).expectError(WebClientRequestException.class)
                .verify(Duration.ofSeconds(2));
        assertEquals(2, calls.get());

        calls.set(0);
        StepVerifier.create(httpListener(request -> {
            calls.incrementAndGet();
            return Mono.error(new WebClientRequestException(new SSLHandshakeException("invalid certificate"),
                    HttpMethod.GET, URI.create("https://example.test/search"), HttpHeaders.EMPTY));
        }).feedsUpdate(new FeedSearchRequest(null, "Katowice")))
                .expectError(WebClientRequestException.class).verify(Duration.ofSeconds(2));
        assertEquals(1, calls.get());

        calls.set(0);
        StepVerifier.create(httpListener(request -> {
            calls.incrementAndGet();
            return Mono.just(ClientResponse.create(HttpStatus.OK).header("Content-Type", "application/json")
                    .body("not-json").build());
        }).feedsUpdate(new FeedSearchRequest(null, "Katowice")))
                .expectError().verify(Duration.ofSeconds(2));
        assertEquals(1, calls.get());
    }

    private FeedListener httpListener(org.springframework.web.reactive.function.client.ExchangeFunction exchange) {
        return new FeedListener(WebClient.builder().exchangeFunction(exchange),
                new AllNewsApiProperties(URI.create("https://api.allnewsapi.com"), "test-key"),
                JsonMapper.builder().build(), Mappers.getMapper(FeedMapper.class), storingService());
    }

    private FeedListener listener(FeedService service, AtomicInteger calls) {
        var builder = WebClient.builder().exchangeFunction(request -> {
            calls.incrementAndGet();
            return Mono.just(ClientResponse.create(HttpStatus.OK)
                    .header("Content-Type", "application/json")
                    .body("{\"articles\":[{\"title\":\"Report\"}]}").build());
        });
        return new FeedListener(builder,
                new AllNewsApiProperties(URI.create("https://api.allnewsapi.com"), "test-key"),
                JsonMapper.builder().build(), Mappers.getMapper(FeedMapper.class), service);
    }

    private FeedService storingService() {
        var sequence = new AtomicInteger();
        return service(entries -> Flux.fromIterable(entries).map(entry -> new FeedHistoryEntry(
                "stored-" + sequence.incrementAndGet(), entry.requestedArea(), entry.collectedAt(),
                entry.channel(), entry.publisherClassification(), entry.article())));
    }

    @SuppressWarnings("unchecked")
    private FeedService service(Function<List<FeedHistoryEntry>, Flux<FeedHistoryEntry>> writer) {
        var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("saveAll", method.getName());
                    return Flux.defer(() -> writer.apply((List<FeedHistoryEntry>) args[0]));
                });
        return new FeedService(repository);
    }

}
