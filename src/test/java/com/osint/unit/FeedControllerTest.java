package com.osint.unit;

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
                    "nationId=pl&cityId=katowice", "nationId=pl&regionId=slaskie",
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

    private WebTestClient client(FeedMapper mapper, Flux<FeedHistoryEntry> history, AtomicInteger calls) {
        var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId", method.getName());
                    assertArrayEquals(new Object[]{"pl", "slaskie", "katowice"}, args);
                    calls.incrementAndGet();
                    return history;
                });
        return WebTestClient.bindToController(new FeedController(new FeedService(repository), mapper)).build();
    }
}
