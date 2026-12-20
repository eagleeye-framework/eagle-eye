package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import java.time.Instant;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.ReactiveMongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import reactor.core.publisher.Flux;

/** Filters publication recency before paging while retaining Mongo observation ordering. */
public class FeedHistorySearchImpl implements FeedHistorySearch {
    private static final List<DateTimeFormatter> PUBLICATION_FORMATS = List.of(
            DateTimeFormatter.RFC_1123_DATE_TIME,
            DateTimeFormatter.ISO_OFFSET_DATE_TIME,
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ssXXX", Locale.ROOT));
    private final ReactiveMongoOperations template;

    public FeedHistorySearchImpl(ReactiveMongoOperations template) {
        this.template = template;
    }

    @Override
    public Flux<FeedHistoryEntry> search(String nationId, String regionId, String cityId,
                                         String keyword, Pageable pageable) {
        return Flux.defer(() -> {
            var now = Instant.now();
            var cutoff = now.minus(Duration.ofDays(7));
            var query = new Query().with(pageable.getSort());
            if (nationId != null) query.addCriteria(Criteria.where("requestedArea.nationId").is(nationId));
            if (regionId != null) query.addCriteria(Criteria.where("requestedArea.regionId").is(regionId));
            if (cityId != null) query.addCriteria(Criteria.where("requestedArea.cityId").is(cityId));
            if (keyword != null) {
                String literal = Pattern.quote(keyword);
                query.addCriteria(new Criteria().orOperator(
                        Criteria.where("article.title").regex(literal, "i"),
                        Criteria.where("article.description").regex(literal, "i"),
                        Criteria.where("article.content").regex(literal, "i"),
                        Criteria.where("rssItem.title").regex(literal, "i"),
                        Criteria.where("rssItem.description").regex(literal, "i")));
            }
            // Stored publication strings mix RFC 1123 and offset ISO formats. Filter the
            // streamed observations before paging without guessing a timezone or migrating history.
            var matches = template.find(query, FeedHistoryEntry.class)
                    .filter(feed -> publishedWithin(feed, cutoff, now));
            return pageable.isPaged()
                    ? matches.skip(pageable.getOffset()).take(pageable.getPageSize()) : matches;
        });
    }

    private boolean publishedWithin(FeedHistoryEntry feed, Instant cutoff, Instant now) {
        var timestamp = feed.article() != null ? feed.article().publishedAt()
                : feed.rssItem() != null ? feed.rssItem().pubDate() : null;
        if (timestamp == null || timestamp.isBlank()) return false;
        for (var format : PUBLICATION_FORMATS) {
            try {
                var published = OffsetDateTime.parse(timestamp.trim(), format).toInstant();
                return !published.isBefore(cutoff) && !published.isAfter(now);
            } catch (DateTimeParseException ignored) {
                // Try the next explicit-offset format. Never fall back to collection time.
            }
        }
        return false;
    }
}
