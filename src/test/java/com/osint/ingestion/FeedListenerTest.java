package com.osint.ingestion;

import com.osint.support.TestPlaces;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.ingestion.FeedListener;
import com.osint.mapper.FeedMapper;
import com.osint.service.FeedService;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.messaging.support.MessageBuilder;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class FeedListenerTest {
    @Test
    void storesTheMappedReportAndPropagatesWriteOrParsingErrors() throws Exception {
        var calls = new AtomicInteger();
        var failure = new IllegalStateException("Mongo unavailable");
        var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("save", method.getName());
                    var entry = (FeedHistoryEntry) args[0];
                    assertEquals("katowice", entry.requestedArea().cityId());
                    assertEquals("us", entry.article().country());
                    return calls.incrementAndGet() == 1 ? Mono.just(entry) : Mono.error(failure);
                });
        var listener = new FeedListener(new FeedService(repository, JsonMapper.builder().build(), TestPlaces.empty()), JsonMapper.builder().build(),
                Mappers.getMapper(FeedMapper.class)).rawReports();
        var json = Files.readString(Path.of("docs/examples/collector-raw-report.json"));
        listener.accept(MessageBuilder.withPayload(json).build());
        var exhausted = assertThrows(IllegalStateException.class,
                () -> listener.accept(MessageBuilder.withPayload(json).build()));
        assertTrue(reactor.core.Exceptions.isRetryExhausted(exhausted));
        assertSame(failure, exhausted.getCause());
        assertThrows(RuntimeException.class, () -> listener.accept(MessageBuilder.withPayload("invalid").build()));
        assertThrows(IllegalArgumentException.class, () -> listener.accept(MessageBuilder.withPayload("null").build()));
        assertEquals(2, calls.get());
    }

    @Test
    void missingMessageIdIsRejectedBeforeMongoCanGenerateAnId() {
        var calls = new AtomicInteger();
        var repository = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    calls.incrementAndGet();
                    throw new AssertionError("Invalid reports must not reach Mongo");
                });
        var listener = new FeedListener(new FeedService(repository, JsonMapper.builder().build(), TestPlaces.empty()), JsonMapper.builder().build(),
                Mappers.getMapper(FeedMapper.class)).rawReports();
        for (String payload : java.util.List.of("{}", "{\"messageId\":null}")) {
            assertThrows(IllegalArgumentException.class,
                    () -> listener.accept(MessageBuilder.withPayload(payload).build()));
        }
        assertEquals(0, calls.get());
    }
}
