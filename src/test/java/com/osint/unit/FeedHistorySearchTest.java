package com.osint.unit;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistorySearchImpl;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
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
        assertEquals(new Document("requestedArea.nationId", "pl")
                .append("requestedArea.regionId", "slaskie"), captured.get().getQueryObject());
        repository.search(null, null, null, "fire", page()).blockLast();
        assertEquals(java.util.Set.of("$or"), captured.get().getQueryObject().keySet());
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
