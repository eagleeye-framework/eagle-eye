package com.osint.service;

import com.osint.support.TestPlaces;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.service.FeedService;
import tools.jackson.databind.json.JsonMapper;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import reactor.core.Exceptions;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.junit.jupiter.api.Assertions.*;

class FeedServiceRetryTest {
    @Test
    void transientWriteFailureCanRecoverWithinRetryBudget() {
        var attempts = new AtomicInteger();
        var entry = FeedHistoryEntry.builder().id("same-observation").build();
        StepVerifier.withVirtualTime(() -> service(Mono.defer(() ->
                        attempts.incrementAndGet() < 3
                                ? Mono.error(new IllegalStateException("Temporary failure"))
                                : Mono.just(entry))).storeHistoryFeed(entry))
                .thenAwait(Duration.ofSeconds(5))
                .expectComplete().verify(Duration.ofSeconds(5));
        assertEquals(3, attempts.get());
    }

    @Test
    void exhaustedWriteRetriesPropagateTheOriginalCauseForBinderRecovery() {
        var attempts = new AtomicInteger();
        var failure = new IllegalStateException("Mongo unavailable");
        StepVerifier.withVirtualTime(() -> service(Mono.defer(() -> {
                    attempts.incrementAndGet();
                    return Mono.error(failure);
                })).storeHistoryFeed(FeedHistoryEntry.builder().id("same-observation").build()))
                .thenAwait(Duration.ofSeconds(5))
                .expectErrorSatisfies(error -> {
                    assertTrue(Exceptions.isRetryExhausted(error));
                    assertSame(failure, error.getCause());
                }).verify(Duration.ofSeconds(5));
        assertEquals(4, attempts.get(), "One initial subscription plus three retries");
    }

    private FeedService service(Mono<FeedHistoryEntry> write) {
        var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("save", method.getName());
                    return write;
                });
        return new FeedService(repository, JsonMapper.builder().build(), TestPlaces.empty());
    }
}
