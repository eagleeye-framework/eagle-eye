package com.osint.integration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.osint.model.AllNewsApiArticle;
import com.osint.model.FeedSearchRequest;
import com.osint.ingestion.FeedListener;
import com.osint.allnewsapi.AllNewsApiProperties;
import com.osint.service.FeedService;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import java.net.URI;
import com.osint.model.RequestedArea;
import com.osint.mapper.FeedMapper;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.source.PublisherClassification;
import com.osint.source.GeographicScope;
import com.osint.source.SourceChannel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.core.env.Environment;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "EAGLE_EYE_TEST_MONGODB_URI", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eagle-eye.allnewsapi.api-key=", "eagle-eye.collection.enabled=false"})
class FeedHistoryRepositoryIntegrationTest {
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry properties) {
        properties.add("spring.mongodb.uri", () -> System.getenv("EAGLE_EYE_TEST_MONGODB_URI"));
    }

    @Autowired FeedHistoryRepository repository;
    @Autowired JsonMapper mapper;
    @Autowired FeedMapper feedMapper;
    @Autowired Environment environment;
    @Autowired FeedService service;

    @Test
    void storesDistinctObservationsAndReadsThemByCity() throws Exception {
        var response = mapper.readTree(Files.readString(Path.of("docs/examples/allnewsapi-news-search-response.json")));
        var input = (ObjectNode) response.get("articles").get(0).deepCopy();
        String url = "https://example.test/history/" + UUID.randomUUID();
        input.put("url", url);
        input.put("futureProviderField", "retained");
        String city = "test-city-" + UUID.randomUUID();
        var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", city);
        var article = mapper.treeToValue(input, AllNewsApiArticle.class);
        var earlier = Instant.parse("2026-12-12T10:00:00Z");
        var later = earlier.plusSeconds(3600);
        List<String> insertedIds = new ArrayList<>();
        try {
            var first = repository.save(feedMapper.toHistory(article, earlier, SourceChannel.API,
                    null, area)).block(TIMEOUT);
            assertNotNull(first);
            insertedIds.add(first.id());
            var second = repository.save(feedMapper.toHistory(article, later, SourceChannel.API,
                    PublisherClassification.UNOFFICIAL, area)).block(TIMEOUT);
            assertNotNull(second);
            insertedIds.add(second.id());

            assertNotNull(first.id());
            assertNotEquals(first.id(), second.id());
            var otherArea = new RequestedArea(GeographicScope.CITY, "cz", "slaskie", city);
            var unrelated = repository.save(feedMapper.toHistory(article, later, SourceChannel.API,
                    null, otherArea)).block(TIMEOUT);
            assertNotNull(unrelated);
            insertedIds.add(unrelated.id());
            var history = repository.findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
                            area.nationId(), area.regionId(), area.cityId())
                    .sort(java.util.Comparator.comparing(FeedHistoryEntry::collectedAt).reversed())
                    .collectList().block(TIMEOUT);
            assertNotNull(history);
            assertEquals(2, history.size());
            assertEquals(List.of(later, earlier), history.stream().map(FeedHistoryEntry::collectedAt).toList());
            assertEquals(article, history.getFirst().article());
            assertEquals(area, history.getFirst().requestedArea());
            var client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                    + environment.getRequiredProperty("local.server.port")).build();
            var http = client.get().uri(uri -> uri.path("/api/feeds")
                    .queryParam("nationId", area.nationId()).queryParam("regionId", area.regionId())
                    .queryParam("cityId", area.cityId()).build())
                    .exchange().expectStatus().isOk().expectBody().returnResult();
            var items = mapper.readTree(http.getResponseBody());
            assertEquals(2, items.size(), "same city ID in another nation must not leak into the feed");
            var returnedIds = new java.util.HashSet<String>();
            for (var item : items) {
                returnedIds.add(item.get("id").asString());
                assertEquals("pl", item.get("requestedArea").get("nationId").asString());
                assertEquals(input, item.get("article"));
                assertFalse(item.has("_class"));
            }
            assertEquals(java.util.Set.of(first.id(), second.id()), returnedIds);

            assertEquals(SourceChannel.API, history.getFirst().channel());
            assertEquals(PublisherClassification.UNOFFICIAL, history.getFirst().publisherClassification());
            assertNull(history.get(1).publisherClassification());
            assertNull(feedMapper.toResponse(history.get(1)).publisherClassification());
            var apiResponse = mapper.valueToTree(feedMapper.toResponse(history.getFirst()));
            assertEquals(second.id(), apiResponse.get("id").asString());
            assertEquals(later.toString(), apiResponse.get("collectedAt").asString());
            assertEquals(city, apiResponse.get("requestedArea").get("cityId").asString());
            assertEquals("API", apiResponse.get("channel").asString());
            assertEquals("UNOFFICIAL", apiResponse.get("publisherClassification").asString());
            assertEquals(input, apiResponse.get("article"));
            assertFalse(apiResponse.has("_id"));
            assertFalse(apiResponse.has("_class"));
            assertFalse(apiResponse.has("coverage"));
        } finally {
            repository.deleteAllById(insertedIds).block(TIMEOUT);
        }
    }
    @Test
    void fetchedPageIsSavedAndAvailableThroughCityApi() throws Exception {
        var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "listener-" + UUID.randomUUID());
        var json = Files.readString(Path.of("docs/examples/allnewsapi-news-search-response.json"));
        var builder = WebClient.builder().exchangeFunction(request -> Mono.just(
                ClientResponse.create(HttpStatus.OK).header("Content-Type", "application/json")
                        .body(json).build()));
        var listener = new FeedListener(builder,
                new AllNewsApiProperties(URI.create("https://api.allnewsapi.com"), "test-key"),
                mapper, feedMapper, service);
        try {
            var saved = listener.feedsUpdate(new FeedSearchRequest(area, "Katowice")).block(TIMEOUT);
            assertNotNull(saved);
            assertEquals(10, saved.size());
            for (var entry : saved) {
                assertNotNull(entry.id());
                assertEquals(area, entry.requestedArea());
                assertEquals(SourceChannel.API, entry.channel());
                assertEquals(PublisherClassification.OFFICIAL, entry.publisherClassification());
            }
            var client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                    + environment.getRequiredProperty("local.server.port")).build();
            var result = client.get().uri(uri -> uri.path("/api/feeds")
                    .queryParam("nationId", area.nationId()).queryParam("regionId", area.regionId())
                    .queryParam("cityId", area.cityId()).build())
                    .exchange().expectStatus().isOk().expectBody().returnResult();
            var items = mapper.readTree(result.getResponseBody());
            assertEquals(10, items.size());
            var returnedIds = new java.util.HashSet<String>();
            for (var item : items) {
                returnedIds.add(item.get("id").asString());
                assertEquals("OFFICIAL", item.get("publisherClassification").asString());
                assertEquals(area.cityId(), item.get("requestedArea").get("cityId").asString());
            }
            assertEquals(saved.stream().map(FeedHistoryEntry::id).collect(java.util.stream.Collectors.toSet()), returnedIds);
        } finally {
            repository.findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
                    area.nationId(), area.regionId(), area.cityId())
                    .flatMap(repository::delete).then().block(TIMEOUT);
        }
    }

    @Test
    void cityPagesAreBoundedNewestFirstWithStableTies() throws Exception {
        String suffix = UUID.randomUUID().toString();
        var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "pages-" + suffix);
        var earlier = Instant.parse("2026-12-12T10:00:00Z");
        var later = earlier.plusSeconds(3600);
        var records = List.of(
                new FeedHistoryEntry("older-" + suffix, area, earlier, SourceChannel.API, null, null),
                new FeedHistoryEntry("page-a-" + suffix, area, later, SourceChannel.API, null, null),
                new FeedHistoryEntry("page-b-" + suffix, area, later, SourceChannel.API, null, null),
                new FeedHistoryEntry("foreign-" + suffix,
                        new RequestedArea(GeographicScope.CITY, "cz", area.regionId(), area.cityId()),
                        later.plusSeconds(3600), SourceChannel.API, null, null));
        var ids = records.stream().map(FeedHistoryEntry::id).toList();
        try {
            repository.saveAll(records).then().block(TIMEOUT);
            var client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:"
                    + environment.getRequiredProperty("local.server.port")).build();
            var expectedIds = List.of("page-b-" + suffix, "page-a-" + suffix, "older-" + suffix);
            for (int page = 0; page <= expectedIds.size(); page++) {
                int currentPage = page;
                var result = client.get().uri(uri -> uri.path("/api/feeds")
                                .queryParam("nationId", area.nationId()).queryParam("regionId", area.regionId())
                                .queryParam("cityId", area.cityId()).queryParam("page", currentPage)
                                .queryParam("size", 1).build())
                        .exchange().expectStatus().isOk().expectBody().returnResult();
                var items = mapper.readTree(result.getResponseBody());
                assertEquals(page < expectedIds.size() ? 1 : 0, items.size());
                if (page < expectedIds.size()) {
                    assertEquals(expectedIds.get(page), items.get(0).get("id").asString());
                }
            }
        } finally {
            repository.deleteAllById(ids).block(TIMEOUT);
        }
    }

}
