package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistorySearchImpl;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import com.osint.model.RssItem;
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
        assertEquals(0, query.getSkip());
        assertEquals(0, query.getLimit());
        assertEquals(new Document("collectedAt", -1).append("id", -1), query.getSortObject());
    }

    @Test
    void regionSearchOmitsCityAndTextWhileKeywordSearchOmitsAllAreaFilters() {
        var captured = new AtomicReference<Query>();
        var repository = repository(captured);
        repository.search("pl", "slaskie", null, null, page()).blockLast();
        var regionFilter = captured.get().getQueryObject();
        assertEquals(java.util.Set.of("requestedArea.nationId", "requestedArea.regionId"),
                regionFilter.keySet());
        assertEquals("pl", regionFilter.getString("requestedArea.nationId"));
        assertEquals("slaskie", regionFilter.getString("requestedArea.regionId"));
        repository.search(null, null, null, "fire", page()).blockLast();
        assertEquals(java.util.Set.of("$or"), captured.get().getQueryObject().keySet());
    }

    @Test
    void filtersPublicationBeforePagingAndIgnoresCollectionAge() {
        var now = Instant.now();
        var recent = now.minus(Duration.ofHours(2)).toString();
        var old = now.minus(Duration.ofDays(9)).toString();
        var future = now.plus(Duration.ofDays(1)).toString();
        var rows = List.of(rss("old-recollected", old, now), rss("first", recent, now),
                rss("missing", null, now), rss("invalid", "bad date", now),
                rss("future", future, now), rss("second", recent, now.minus(Duration.ofDays(9))),
                rss("third", recent, now));
        var captured = new AtomicReference<Query>();
        var repository = repository(captured, Flux.fromIterable(rows));
        var result = repository.search(null, null, null, null,
                PageRequest.of(1, 1, page().getSort())).map(FeedHistoryEntry::id).collectList().block();
        assertEquals(List.of("second"), result);
        assertTrue(captured.get().getQueryObject().isEmpty());
    }

    @Test
    void acceptsRssAndProviderOffsetDatesButRejectsUnspecifiedTimezone() {
        var now = Instant.now();
        var recent = now.minus(Duration.ofHours(2)).atOffset(ZoneOffset.ofHours(1));
        var rssDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(recent);
        var providerDate = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ssXXX").format(recent);
        var article = tools.jackson.databind.json.JsonMapper.builder().build().convertValue(
                java.util.Map.of("publishedAt", providerDate), com.osint.model.AllNewsApiArticle.class);
        var rows = List.of(rss("rss", rssDate, now),
                FeedHistoryEntry.builder().id("api").article(article).build(),
                rss("outside-day", now.minus(Duration.ofDays(3)).toString(), now),
                rss("no-timezone", providerDate.substring(0, 19), now));
        var result = repository(new AtomicReference<>(), Flux.fromIterable(rows))
                .search(null, null, null, null, Pageable.unpaged()).map(FeedHistoryEntry::id).collectList().block();
        assertEquals(List.of("rss", "api"), result);
    }

    @Test
    void latestAndHistorySplitExactlyAt24HoursUsingPublicationTime() {
        var anchor = Instant.parse("2026-01-03T12:00:00Z");
        var cutoff = anchor.minus(Duration.ofDays(1));
        var rows = Flux.just(rss("old-a", cutoff.minusSeconds(1).toString(), anchor),
                rss("current", anchor.minusSeconds(10).toString(), anchor),
                rss("boundary", cutoff.toString(), anchor),
                rss("old-z", cutoff.minusSeconds(1).toString(), anchor),
                rss("ancient", anchor.minus(Duration.ofDays(90)).toString(), anchor),
                rss("missing", null, anchor), rss("invalid", "bad date", anchor),
                rss("future", anchor.plusSeconds(1).toString(), anchor));
        var repository = repository(new AtomicReference<>(), rows);
        assertEquals(List.of("current", "boundary"), repository.latest("pl", null, null, null, anchor,
                Pageable.unpaged()).map(FeedHistoryEntry::id).collectList().block());
        assertEquals(List.of("old-z", "old-a", "ancient"), repository.history("pl", null, null, null, anchor,
                Pageable.unpaged()).map(FeedHistoryEntry::id).collectList().block());
        assertEquals(List.of("old-a"), repository.history("pl", null, null, null, anchor,
                PageRequest.of(1, 1)).map(FeedHistoryEntry::id).collectList().block());
    }

    @Test
    void historyAppliesAreaAndLiteralKeywordWithoutMongoPaginationOrCollectionSorting() {
        var captured = new AtomicReference<Query>();
        repository(captured).history("it", "lazio", "roma", ".*", Instant.parse("2026-01-03T12:00:00Z"),
                PageRequest.of(2, 5)).blockLast();
        var query = captured.get();
        assertEquals("it", query.getQueryObject().getString("requestedArea.nationId"));
        assertEquals("lazio", query.getQueryObject().getString("requestedArea.regionId"));
        assertEquals("roma", query.getQueryObject().getString("requestedArea.cityId"));
        var alternatives = query.getQueryObject().getList("$or", Document.class);
        var pattern = (Pattern) alternatives.getFirst().values().iterator().next();
        assertTrue(pattern.matcher("literal .* keyword").find());
        assertFalse(pattern.matcher("anything").find());
        assertEquals(0, query.getSkip());
        assertEquals(0, query.getLimit());
        assertTrue(query.getSortObject().isEmpty());
    }

    private FeedHistoryEntry rss(String id, String pubDate, Instant collectedAt) {
        return FeedHistoryEntry.builder().id(id).collectedAt(collectedAt)
                .rssItem(new RssItem(id, null, null, pubDate, null)).build();
    }

    private PageRequest page() {
        return PageRequest.of(2, 5, Sort.by(Sort.Direction.DESC, "collectedAt", "id"));
    }

    private FeedHistorySearchImpl repository(AtomicReference<Query> captured) {
        return repository(captured, Flux.empty());
    }

    private FeedHistorySearchImpl repository(AtomicReference<Query> captured, Flux<FeedHistoryEntry> rows) {
        var operations = (ReactiveMongoOperations) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ReactiveMongoOperations.class}, (proxy, method, args) -> {
                    assertEquals("find", method.getName());
                    assertEquals(FeedHistoryEntry.class, args[1]);
                    captured.set((Query) args[0]);
                    return rows;
                });
        return new FeedHistorySearchImpl(operations);
    }
}
