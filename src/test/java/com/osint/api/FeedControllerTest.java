package com.osint.api;

import com.osint.support.TestPlaces;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.osint.api.FeedController;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.mapper.FeedMapper;
import com.osint.model.RequestedArea;
import com.osint.service.FeedService;
import com.osint.source.GeographicScope;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class FeedControllerTest {
    @Test
    void returnsCityObservationsAsResponseDtos() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "katowice");
            var entry = FeedHistoryEntry.builder().id("history-id").requestedArea(area)
                    .collectedAt(Instant.parse("2026-12-12T10:00:00Z")).build();
            var calls = new AtomicInteger();
            var client = client(context.getBean(FeedMapper.class), Flux.just(entry), calls);
            var result = client.get().uri("/api/feeds?nationId=pl&regionId=slaskie&cityId=katowice")
                    .exchange().expectStatus().isOk().expectBody().returnResult();
            var json = JsonMapper.builder().build().readTree(result.getResponseBody());
            assertEquals(1, calls.get());
            assertTrue(json.isArray());
            assertEquals("history-id", json.get(0).get("id").asString());
            assertEquals("katowice", json.get(0).get("requestedArea").get("cityId").asString());
            assertFalse(json.get(0).has("_class"));
            assertFalse(json.get(0).has("_id"));
        }
    }

    @Test
    void rejectsMissingOrBlankAreaIdsWithoutQueryingMongo() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var calls = new AtomicInteger();
            var client = client(context.getBean(FeedMapper.class), Flux.empty(), calls);
            for (var query : List.of("regionId=slaskie&cityId=katowice",
                    "nationId=pl&cityId=katowice", "nationId=pl&keyword=%20",
                    "nationId=&regionId=slaskie&cityId=katowice",
                    "nationId=pl&regionId=&cityId=katowice",
                    "nationId=pl&regionId=slaskie&cityId=%20")) {
                client.get().uri(java.net.URI.create("/api/feeds?" + query)).exchange().expectStatus().isBadRequest();
            }
            assertEquals(0, calls.get());
        }
    }

    @Test
    void returnsAnEmptyArrayForACityWithoutHistory() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var calls = new AtomicInteger();
            var result = client(context.getBean(FeedMapper.class), Flux.empty(), calls)
                    .get().uri("/api/feeds?nationId=pl&regionId=slaskie&cityId=katowice")
                    .exchange().expectStatus().isOk().expectBody().returnResult();
            assertEquals(0, JsonMapper.builder().build().readTree(result.getResponseBody()).size());
            assertEquals(1, calls.get());
        }
    }

    @Test
    void forwardsExplicitPageAndSizeToMongo() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var calls = new AtomicInteger();
            client(context.getBean(FeedMapper.class), Flux.empty(), calls, 2, 5)
                    .get().uri("/api/feeds?nationId=pl&regionId=slaskie&cityId=katowice&page=2&size=5")
                    .exchange().expectStatus().isOk();
            assertEquals(1, calls.get());
        }
    }

    @Test
    void rejectsInvalidPaginationWithoutQueryingMongo() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var calls = new AtomicInteger();
            var client = client(context.getBean(FeedMapper.class), Flux.empty(), calls);
            for (var query : List.of("page=-1", "size=0", "size=-1", "size=101", "page=abc", "size=abc")) {
                client.get().uri("/api/feeds?nationId=pl&regionId=slaskie&cityId=katowice&" + query)
                        .exchange().expectStatus().isBadRequest();
            }
            assertEquals(0, calls.get());
        }
    }

    @Test
    void supportsCountryAndRegionSearchesWithAnOptionalKeyword() {
        var calls = new AtomicInteger();
        var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("search", method.getName());
                    assertEquals("pl", args[0]);
                    assertNull(args[2]);
                    if (calls.get() == 0) {
                        assertNull(args[1]);
                        assertNull(args[3]);
                    } else {
                        assertEquals("slaskie", args[1]);
                        assertEquals("fire.*", args[3]);
                    }
                    calls.incrementAndGet();
                    return Flux.empty();
                });
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var client = WebTestClient.bindToController(new FeedController(new FeedService(repository, JsonMapper.builder().build(), TestPlaces.empty()),
                    context.getBean(FeedMapper.class))).build();
            client.get().uri("/api/feeds?nationId=pl").exchange()
                    .expectStatus().isOk().expectBody().json("[]");
            client.get().uri("/api/feeds?nationId=pl&regionId=slaskie&keyword=fire.*").exchange()
                    .expectStatus().isOk().expectBody().json("[]");
            assertEquals(2, calls.get());
        }
    }

    @Test
    void timelineRoutesForwardKeywordAnchorAndDefaultsAndReturnNormalizedDates() {
        var anchor = Instant.parse("2026-01-03T12:00:00Z");
        var timestamp = "Thu, 01 Jan 2026 10:00:00 +0100";
        for (var route : List.of("latest", "history")) {
            var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                        assertEquals(route, method.getName());
                        assertEquals("pl", args[0]);
                        assertEquals("fire.*", args[3]);
                        assertEquals(anchor, args[4]);
                        var pageable = (org.springframework.data.domain.Pageable) args[5];
                        assertEquals(0, pageable.getPageNumber());
                        assertEquals(route.equals("latest") ? 10 : 20, pageable.getPageSize());
                        return Flux.just(FeedHistoryEntry.builder().id("report")
                                .rssItem(new com.osint.model.RssItem("Title", null, null, timestamp, null)).build());
                    });
            try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
                var client = WebTestClient.bindToController(new FeedController(
                        new FeedService(repository, JsonMapper.builder().build(), TestPlaces.empty()),
                        context.getBean(FeedMapper.class))).build();
                var response = client.get().uri("/api/feeds/" + route
                        + "?nationId=pl&keyword=fire.*&asOf=" + anchor).exchange()
                        .expectStatus().isOk().expectBody().returnResult();
                var item = JsonMapper.builder().build().readTree(response.getResponseBody()).get(0);
                assertEquals("2026-01-01T09:00:00Z", item.get("publishedAt").asString());
                assertEquals(timestamp, item.get("observation").get("rssItem").get("pubDate").asString());
            }
        }
    }

    @Test
    void timelineRoutesRejectInvalidInputsBeforeQueryingHistory() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var calls = new AtomicInteger();
            var client = client(context.getBean(FeedMapper.class), Flux.empty(), calls);
            for (var route : List.of("latest", "history")) {
                for (var query : List.of("nationId=", "nationId=pl&cityId=roma", "nationId=pl&keyword=%20",
                        "nationId=pl&page=-1", "nationId=pl&size=101", "nationId=pl&asOf=invalid",
                        "nationId=pl&asOf=" + Instant.now().plusSeconds(3600))) {
                    client.get().uri(java.net.URI.create("/api/feeds/" + route + "?" + query))
                            .exchange().expectStatus().isBadRequest();
                }
            }
            assertEquals(0, calls.get());
        }
    }

    @Test
    void timelineRoutesEnrichThePageBeforeWrappingPublicationMetadata() {
        var timestamp = "Thu, 01 Jan 2026 10:00:00 +0100";
        var located = FeedHistoryEntry.builder().id("located")
                .rssItem(new com.osint.model.RssItem("Szkolenie", null,
                        "W Bielsku-Białej odbyło się szkolenie.", timestamp, null)).build();
        var unlocated = FeedHistoryEntry.builder().id("unlocated")
                .rssItem(new com.osint.model.RssItem("Raport bez lokalizacji", null, null, timestamp, null)).build();
        var queries = new AtomicInteger();
        var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertTrue(List.of("latest", "history").contains(method.getName()));
                    queries.incrementAndGet();
                    return Flux.just(located, unlocated);
                });
        var placeQueries = new AtomicInteger();
        var places = (com.osint.db.repository.PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{com.osint.db.repository.PlaceRepository.class}, (proxy, method, args) -> {
                    assertEquals("findAllById", method.getName());
                    placeQueries.incrementAndGet();
                    return List.of(com.osint.db.model.Place.builder().geoId("3103402").name("Bielsko-Biała")
                            .countryCode("PL").placeType(com.osint.db.model.PlaceType.LOCALITY)
                            .latitude(49.8224).longitude(19.0469).build());
                });
        var service = new FeedService(repository, JsonMapper.builder().build(), com.osint.support.PlaceServices.withRepository(places));
        org.springframework.test.util.ReflectionTestUtils.setField(service, "locationRulesFile",
                "docs/research/poland-event-location-rules.json");
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var client = WebTestClient.bindToController(new FeedController(service, context.getBean(FeedMapper.class))).build();
            for (var route : List.of("latest", "history")) {
                var response = client.get().uri("/api/feeds/" + route + "?nationId=pl").exchange()
                        .expectStatus().isOk().expectBody().returnResult();
                var items = JsonMapper.builder().build().readTree(response.getResponseBody());
                assertEquals(2, items.size());
                assertEquals("located", items.get(0).get("observation").get("id").asString());
                var location = items.get(0).get("observation").get("eventLocation");
                assertEquals("3103402", location.get("placeId").asString());
                assertEquals("CITY_CENTER", location.get("precision").asString());
                assertEquals("DESCRIPTION", location.get("evidence").get("field").asString());
                assertEquals("2026-01-01T09:00:00Z", items.get(0).get("publishedAt").asString());
                assertTrue(items.get(1).get("observation").get("eventLocation").isNull());
            }
        }
        assertEquals(2, queries.get(), "One history query per endpoint");
        assertEquals(2, placeQueries.get(), "One candidate lookup per page");
    }

    private WebTestClient client(FeedMapper mapper, Flux<FeedHistoryEntry> history, AtomicInteger calls) {
        return client(mapper, history, calls, 0, 20);
    }

    private WebTestClient client(FeedMapper mapper, Flux<FeedHistoryEntry> history, AtomicInteger calls, int page, int size) {
        var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("search", method.getName());
                    assertNull(args[3]);
                    assertArrayEquals(new Object[]{"pl", "slaskie", "katowice"}, java.util.Arrays.copyOf(args, 3));
                    var pageable = (org.springframework.data.domain.Pageable) args[4];
                    assertEquals(page, pageable.getPageNumber());
                    assertEquals(size, pageable.getPageSize());
                    assertEquals(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC,
                            "collectedAt", "id"), pageable.getSort());
                    calls.incrementAndGet();
                    return history;
                });
        return WebTestClient.bindToController(new FeedController(new FeedService(repository, JsonMapper.builder().build(), TestPlaces.empty()), mapper)).build();
    }
}
