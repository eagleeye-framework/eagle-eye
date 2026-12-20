package com.osint.unit;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistorySearchImpl;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.ReactiveMongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import reactor.core.publisher.Flux;

import static org.junit.jupiter.api.Assertions.*;

class FeedHistorySearchTest {
    @Test
    void combinesParentScopedAreaAndLiteralTextBeforePaging() {
        var captured = new AtomicReference<Query>();
        var repository = repository(captured);
        repository.search("pl", "slaskie", "katowice", ".*Ż", page()).blockLast();
        var query = captured.get();
        var filter = query.getQueryObject();
        assertEquals("pl", filter.getString("requestedArea.nationId"));
        assertEquals("slaskie", filter.getString("requestedArea.regionId"));
        assertEquals("katowice", filter.getString("requestedArea.cityId"));
        var alternatives = filter.getList("$or", Document.class);
        assertEquals(List.of("article.title", "article.description", "article.content",
                "rssItem.title", "rssItem.description"),
                alternatives.stream().map(d -> d.keySet().iterator().next()).toList());
        for (var alternative : alternatives) {
            var pattern = (Pattern) alternative.values().iterator().next();
            assertTrue(pattern.matcher("prefix .*Ż suffix").find());
            assertFalse(pattern.matcher("anything Ż").find());
            assertTrue((pattern.flags() & Pattern.CASE_INSENSITIVE) != 0);
        }
        assertEquals(10, query.getSkip());
        assertEquals(5, query.getLimit());
        assertEquals(new Document("collectedAt", -1).append("id", -1), query.getSortObject());
    }

    @Test
    void regionSearchOmitsCityAndTextWhileKeywordSearchOmitsAllAreaFilters() {
        var captured = new AtomicReference<Query>();
        var repository = repository(captured);
        repository.search("pl", "slaskie", null, null, page()).blockLast();
        var regionFilter = captured.get().getQueryObject();
        assertEquals(java.util.Set.of("requestedArea.nationId", "requestedArea.regionId", "collectedAt"),
                regionFilter.keySet());
        assertEquals("pl", regionFilter.getString("requestedArea.nationId"));
        assertEquals("slaskie", regionFilter.getString("requestedArea.regionId"));
        repository.search(null, null, null, "fire", page()).blockLast();
        assertEquals(java.util.Set.of("$or", "collectedAt"), captured.get().getQueryObject().keySet());
    }

    @Test
    void searchAlwaysRestrictsCollectionTimeToTheLastDay() {
        var captured = new AtomicReference<Query>();
        var repository = repository(captured);
        var earliestCutoff = Instant.now().minus(1, ChronoUnit.DAYS);
        repository.search(null, null, null, null, Pageable.unpaged()).blockLast();
        var latestCutoff = Instant.now().minus(1, ChronoUnit.DAYS);
        var filter = captured.get().getQueryObject();
        assertEquals(java.util.Set.of("collectedAt"), filter.keySet());
        var cutoff = (Instant) filter.get("collectedAt", Document.class).get("$gte");
        assertFalse(cutoff.isBefore(earliestCutoff));
        assertFalse(cutoff.isAfter(latestCutoff));
    }

    private PageRequest page() {
        return PageRequest.of(2, 5, Sort.by(Sort.Direction.DESC, "collectedAt", "id"));
    }

    private FeedHistorySearchImpl repository(AtomicReference<Query> captured) {
        var operations = (ReactiveMongoOperations) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ReactiveMongoOperations.class}, (proxy, method, args) -> {
                    assertEquals("find", method.getName());
                    assertEquals(FeedHistoryEntry.class, args[1]);
                    captured.set((Query) args[0]);
                    return Flux.empty();
                });
        return new FeedHistorySearchImpl(operations);
    }
}
