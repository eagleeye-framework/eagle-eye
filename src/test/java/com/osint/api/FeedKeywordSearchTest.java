package com.osint.api;

import com.osint.support.TestPlaces;
import com.osint.api.FeedController;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.mapper.FeedMapper;
import com.osint.service.FeedService;
import tools.jackson.databind.json.JsonMapper;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;

import static org.junit.jupiter.api.Assertions.*;

class FeedKeywordSearchTest {
    @Test
    void searchesLiteralKeywordsWithoutAreaIdsAndUsesBoundedPagination() {
        var calls = new AtomicInteger();
        var client = client("Katowice.*", 2, 5, Flux.empty(), calls);
        client.get().uri("/api/feeds/search?keyword=Katowice.*&page=2&size=5")
                .exchange().expectStatus().isOk().expectBody().json("[]");
        assertEquals(1, calls.get());
    }

    @Test
    void returnsMappedObservationsWithDefaultPagination() {
        var calls = new AtomicInteger();
        var entry = FeedHistoryEntry.builder().id("found").build();
        client("Żywiec", 0, 20, Flux.just(entry), calls).get()
                .uri(uri -> uri.path("/api/feeds/search").queryParam("keyword", "Żywiec").build())
                .exchange().expectStatus().isOk().expectBody().jsonPath("$[0].id").isEqualTo("found");
        assertEquals(1, calls.get());
    }

    @Test
    void rejectsMissingBlankKeywordsAndInvalidPagesBeforeQueryingMongo() {
        var calls = new AtomicInteger();
        var client = client("unused", 0, 20, Flux.empty(), calls);
        for (String query : List.of("", "keyword=", "keyword=%20", "keyword=x&page=-1",
                "keyword=x&size=0", "keyword=x&size=101", "keyword=x&page=abc")) {
            client.get().uri(java.net.URI.create("/api/feeds/search?" + query))
                    .exchange().expectStatus().isBadRequest();
        }
        assertEquals(0, calls.get());
    }

    private WebTestClient client(String keyword, int page, int size,
                                 Flux<FeedHistoryEntry> history, AtomicInteger calls) {
        var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("search", method.getName());
                    assertNull(args[0]);
                    assertNull(args[1]);
                    assertNull(args[2]);
                    assertEquals(keyword, args[3]);
                    var expected = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "collectedAt", "id"));
                    assertEquals(expected, (Pageable) args[4]);
                    calls.incrementAndGet();
                    return history;
                });
        return WebTestClient.bindToController(new FeedController(
                new FeedService(repository, JsonMapper.builder().build(), TestPlaces.empty()), Mappers.getMapper(FeedMapper.class))).build();
    }
}
