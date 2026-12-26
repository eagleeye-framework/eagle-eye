package com.osint.integration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.osint.model.AllNewsApiArticle;
import com.osint.model.RequestedArea;
import com.osint.model.RssItem;
import com.osint.mapper.FeedMapper;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.PlaceRepository;
import com.osint.service.PlaceService;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "EAGLE_EYE_TEST_MONGODB_URI", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.config.import=", "eagle-eye.mongo.history-collection=feed_history_it", "spring.cloud.stream.bindings.rawReports-in-0.consumer.auto-startup=false"})
class FeedHistoryRepositoryIntegrationTest {
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    @Test
    void keywordSearchMatchesBothPayloadsLiterallyAndPagesResults() {
        String suffix = UUID.randomUUID().toString();
        String keyword = suffix + ".*";
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS).minusSeconds(7200);
        var records = new ArrayList<FeedHistoryEntry>();
        for (String field : List.of("title", "description", "content")) {
            var article = mapper.convertValue(java.util.Map.of(field, "prefix " + keyword.toUpperCase(java.util.Locale.ROOT),
                            "publishedAt", now.toString()),
                    AllNewsApiArticle.class);
            records.add(FeedHistoryEntry.builder().id(field + suffix).collectedAt(now)
                    .channel(SourceChannel.API).article(article).build());
        }
        records.add(FeedHistoryEntry.builder().id("rss-title-" + suffix).collectedAt(now)
                .channel(SourceChannel.RSS).rssItem(new RssItem(keyword, null, null, now.toString(), null)).build());
        records.add(FeedHistoryEntry.builder().id("rss-text-" + suffix).collectedAt(now)
                .channel(SourceChannel.RSS).rssItem(new RssItem(null, null, keyword, now.toString(), null)).build());
        records.add(FeedHistoryEntry.builder().id("nonmatch-" + suffix).collectedAt(now)
                .channel(SourceChannel.RSS).rssItem(new RssItem(suffix + "other", keyword, null, now.toString(), null)).build());
        records.add(FeedHistoryEntry.builder().id("expired-" + suffix).collectedAt(now)
                .channel(SourceChannel.RSS).rssItem(new RssItem(keyword, null, null, now.minus(Duration.ofDays(9)).toString(), null)).build());
        var expected = records.subList(0, 5).stream().map(FeedHistoryEntry::id)
                .sorted(java.util.Comparator.reverseOrder()).toList();
        try {
            repository.saveAll(records).then().block(TIMEOUT);
            var found = new ArrayList<String>();
            for (int page = 0; page < 4; page++) {
                var result = repository.search(null, null, null, keyword,
                                PageRequest.of(page, 2, Sort.by(Sort.Direction.DESC, "collectedAt", "id")))
                        .collectList().block(TIMEOUT);
                assertNotNull(result);
                assertTrue(result.size() <= 2);
                found.addAll(result.stream().map(FeedHistoryEntry::id).toList());
            }
            assertEquals(expected, found);
            assertNotNull(repository.findById("expired-" + suffix).block(TIMEOUT));
        } finally {
            repository.deleteAllById(records.stream().map(FeedHistoryEntry::id).toList()).block(TIMEOUT);
        }
    }

    @Test
    void latestFindsOriginalPublicationDatesAcrossOffsetsAndFiltersBeforePaging() {
        String keyword = UUID.randomUUID().toString() + ".*";
        var anchor = Instant.parse("2026-01-03T12:00:00Z");
        var cutoff = anchor.minus(Duration.ofHours(24));
        var area = new RequestedArea(GeographicScope.NATION, "it", null, null);
        var rssDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(cutoff.atOffset(ZoneOffset.MIN));
        var providerDate = "2026-01-04 05:00:00+18:00"; // 11:00 UTC on 3 January.
        var article = mapper.convertValue(java.util.Map.of("title", keyword, "publishedAt", providerDate),
                AllNewsApiArticle.class);
        var records = List.of(
                FeedHistoryEntry.builder().id("latest-rss-" + keyword).requestedArea(area)
                        .collectedAt(cutoff.minus(Duration.ofDays(9)))
                        .rssItem(new RssItem(keyword, null, null, rssDate, null)).build(),
                FeedHistoryEntry.builder().id("latest-api-" + keyword).requestedArea(area).article(article).build(),
                FeedHistoryEntry.builder().id("latest-expired-" + keyword).requestedArea(area).collectedAt(anchor)
                        .rssItem(new RssItem(keyword, null, null, cutoff.minusSeconds(1).toString(), null)).build());
        try {
            repository.saveAll(records).then().block(TIMEOUT);
            var found = new ArrayList<String>();
            for (int page = 0; page < 3; page++) {
                var ids = repository.latest("it", null, null, keyword, anchor, PageRequest.of(page, 1))
                        .map(FeedHistoryEntry::id).collectList().block(TIMEOUT);
                found.addAll(ids);
            }
            assertEquals(List.of(records.get(1).id(), records.getFirst().id()), found);
        } finally {
            repository.deleteAllById(records.stream().map(FeedHistoryEntry::id).toList()).block(TIMEOUT);
        }
    }

    @Autowired PlaceRepository places;

    @Test
    void placeLookupMatchesWholeLocalityNamesAndAliasesOnly() {
        String suffix = UUID.randomUUID().toString();
        String keyword = "York.*" + suffix;
        var records = List.of(
                Place.builder().geoId("exact-" + suffix).name(keyword)
                        .placeType(PlaceType.LOCALITY).build(),
                Place.builder().geoId("alias-" + suffix).name("Another name")
                        .aliases(List.of(keyword)).placeType(PlaceType.LOCALITY).build(),
                Place.builder().geoId("region-" + suffix).name(keyword)
                        .placeType(PlaceType.REGION).build(),
                Place.builder().geoId("partial-" + suffix).name("New " + keyword)
                        .placeType(PlaceType.LOCALITY).build(),
                Place.builder().geoId("regex-" + suffix).name("York-other" + suffix)
                        .placeType(PlaceType.LOCALITY).build(),
                Place.builder().geoId("polish-" + suffix).name("Bielsko-Biała " + suffix)
                        .aliases(List.of("Bielsku-Białej " + suffix))
                        .placeType(PlaceType.LOCALITY).build());
        try {
            places.saveAll(records);
            var service = com.osint.support.PlaceServices.withRepository(places);
            var matches = service.search(keyword.toLowerCase(java.util.Locale.ROOT));
            assertEquals(java.util.Set.of("exact-" + suffix, "alias-" + suffix),
                    matches.stream().map(Place::geoId)
                            .collect(java.util.stream.Collectors.toSet()));
            assertTrue(service.search("missing-" + suffix).isEmpty());
            assertEquals(List.of("polish-" + suffix), service.search("bielsko biala " + suffix)
                    .stream().map(Place::geoId).toList());
            assertEquals(List.of("polish-" + suffix), service.search("Bielsku-Białej " + suffix)
                    .stream().map(Place::geoId).toList());
        } finally {
            places.deleteAllById(records.stream().map(Place::geoId).toList());
        }
    }

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry properties) {
        properties.add("spring.mongodb.uri", () -> System.getenv("EAGLE_EYE_TEST_MONGODB_URI"));
    }

    @Autowired FeedHistoryRepository repository;
    @Autowired JsonMapper mapper;
    @Autowired FeedMapper feedMapper;
    @Autowired Environment environment;
    @Autowired org.springframework.context.ApplicationContext applicationContext;
    @Autowired org.springframework.data.mongodb.core.ReactiveMongoTemplate mongoTemplate;

    @Test
    void rawReportsFunctionIsSelectedAndItsInputBindingIsCreated() {
        assertEquals("rawReports", environment.getProperty("spring.cloud.function.definition"));
        assertNotNull(environment.getProperty("spring.cloud.stream.bindings.rawReports-in-0.destination"));
        assertTrue(applicationContext.containsBean("rawReports"));
        assertTrue(applicationContext.containsBean("rawReports-in-0"), "Spring Cloud Stream must create the input channel");
    }

    @Test
    void storesDistinctObservationsAndReadsThemByCity() throws Exception {
        var response = mapper.readTree(Files.readString(Path.of("docs/examples/collector-raw-report.json")));
        var input = (ObjectNode) response.get("article").deepCopy();
        String url = "https://example.test/history/" + UUID.randomUUID();
        input.put("url", url);
        input.put("publishedAt", Instant.now().minusSeconds(7200).toString());
        input.put("futureProviderField", "retained");
        String city = "test-city-" + UUID.randomUUID();
        var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", city);
        var article = mapper.treeToValue(input, AllNewsApiArticle.class);
        var earlier = Instant.now().truncatedTo(ChronoUnit.MILLIS).minusSeconds(7200);
        var later = earlier.plusSeconds(3600);
        List<String> insertedIds = new ArrayList<>();
        try {
            var first = repository.save(new FeedHistoryEntry(null, area, earlier, SourceChannel.API, null, article)).block(TIMEOUT);
            assertNotNull(first);
            insertedIds.add(first.id());
            assertNotNull(mongoTemplate.findById(first.id(), FeedHistoryEntry.class, "feed_history_it").block(TIMEOUT));
            assertNull(mongoTemplate.findById(first.id(), FeedHistoryEntry.class, "feed_history_pl").block(TIMEOUT));
            var second = repository.save(new FeedHistoryEntry(null, area, later, SourceChannel.API, PublisherClassification.UNOFFICIAL, article)).block(TIMEOUT);
            assertNotNull(second);
            insertedIds.add(second.id());

            assertNotNull(first.id());
            assertNotEquals(first.id(), second.id());
            var otherArea = new RequestedArea(GeographicScope.CITY, "cz", "slaskie", city);
            var unrelated = repository.save(new FeedHistoryEntry(null, otherArea, later, SourceChannel.API, null, article)).block(TIMEOUT);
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
    void cityPagesAreBoundedNewestFirstWithStableTies() throws Exception {
        String suffix = UUID.randomUUID().toString();
        var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "pages-" + suffix);
        var earlier = Instant.now().truncatedTo(ChronoUnit.MILLIS).minusSeconds(7200);
        var later = earlier.plusSeconds(3600);
        var article = mapper.convertValue(java.util.Map.of("publishedAt", earlier.toString()), AllNewsApiArticle.class);
        var records = List.of(
                new FeedHistoryEntry("older-" + suffix, area, earlier, SourceChannel.API, null, article),
                new FeedHistoryEntry("page-a-" + suffix, area, later, SourceChannel.API, null, article),
                new FeedHistoryEntry("page-b-" + suffix, area, later, SourceChannel.API, null, article),
                new FeedHistoryEntry("foreign-" + suffix,
                        new RequestedArea(GeographicScope.CITY, "cz", area.regionId(), area.cityId()),
                        later.plusSeconds(3600), SourceChannel.API, null, article));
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
