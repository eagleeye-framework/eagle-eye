package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.model.PublicationTime;
import java.time.Instant;
import java.time.Duration;
import java.util.Comparator;
import java.util.regex.Pattern;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.ReactiveMongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import reactor.core.publisher.Flux;

/** Filters publication recency before paging while retaining Mongo observation ordering. */
public class FeedHistorySearchImpl implements FeedHistorySearch {
    private final ReactiveMongoOperations template;

    public FeedHistorySearchImpl(ReactiveMongoOperations template) {
        this.template = template;
    }

    @Override
    public Flux<FeedHistoryEntry> latest(String nationId, String regionId, String cityId,
                                         String keyword, Instant asOf, Pageable pageable) {
        return Flux.defer(() -> {
            var now = Instant.now();
            var anchor = asOf == null ? now : asOf;
            if (anchor.isAfter(now)) return Flux.error(new IllegalArgumentException("asOf must not be in the future"));
            var cutoff = anchor.minus(Duration.ofDays(7));
            var matches = template.find(matchingQuery(nationId, regionId, cityId, keyword), FeedHistoryEntry.class)
                    .handle((FeedHistoryEntry feed, reactor.core.publisher.SynchronousSink<PublishedEntry> sink) -> {
                        var published = publicationTime(feed);
                        if (published != null && !published.isBefore(cutoff) && !published.isAfter(anchor)) {
                            sink.next(new PublishedEntry(feed, published));
                        }
                    })
                    .sort(Comparator.comparing(PublishedEntry::publishedAt).reversed()
                            .thenComparing(item -> item.feed().id(), Comparator.nullsLast(Comparator.reverseOrder())))
                    .map(PublishedEntry::feed);
            return pageable.isPaged()
                    ? matches.skip(pageable.getOffset()).take(pageable.getPageSize()) : matches;
        });
    }

    @Override
    public Flux<FeedHistoryEntry> search(String nationId, String regionId, String cityId,
                                         String keyword, Pageable pageable) {
        return Flux.defer(() -> {
            var now = Instant.now();
            var cutoff = now.minus(Duration.ofDays(7));
            var query = matchingQuery(nationId, regionId, cityId, keyword).with(pageable.getSort());
            // Stored publication strings mix RFC 1123 and offset ISO formats. Filter the
            // streamed observations before paging without guessing a timezone or migrating history.
            var matches = template.find(query, FeedHistoryEntry.class)
                    .filter(feed -> publishedWithin(feed, cutoff, now));
            return pageable.isPaged()
                    ? matches.skip(pageable.getOffset()).take(pageable.getPageSize()) : matches;
        });
    }

    private boolean publishedWithin(FeedHistoryEntry feed, Instant cutoff, Instant now) {
        var published = publicationTime(feed);
        return published != null && !published.isBefore(cutoff) && !published.isAfter(now);
    }

    private Query matchingQuery(String nationId, String regionId, String cityId, String keyword) {
        var query = new Query();
        if (nationId != null) query.addCriteria(Criteria.where("requestedArea.nationId").is(nationId));
        if (regionId != null) query.addCriteria(Criteria.where("requestedArea.regionId").is(regionId));
        if (cityId != null) query.addCriteria(Criteria.where("requestedArea.cityId").is(cityId));
        if (keyword != null) {
            var literal = Pattern.quote(keyword);
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("article.title").regex(literal, "i"),
                    Criteria.where("article.description").regex(literal, "i"),
                    Criteria.where("article.content").regex(literal, "i"),
                    Criteria.where("rssItem.title").regex(literal, "i"),
                    Criteria.where("rssItem.description").regex(literal, "i")));
        }
        return query;
    }

    private Instant publicationTime(FeedHistoryEntry feed) {
        var timestamp = feed.article() != null ? feed.article().publishedAt()
                : feed.rssItem() != null ? feed.rssItem().pubDate() : null;
        return PublicationTime.parse(timestamp);
    }

    private record PublishedEntry(FeedHistoryEntry feed, Instant publishedAt) { }
}
