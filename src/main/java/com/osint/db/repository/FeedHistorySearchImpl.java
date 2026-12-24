package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.model.PublicationTime;
import java.time.Instant;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.ReactiveMongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import reactor.core.publisher.Flux;

/** Publication timelines share date handling; legacy search retains Mongo observation ordering. */
public class FeedHistorySearchImpl implements FeedHistorySearch {
    private final ReactiveMongoOperations template;

    public FeedHistorySearchImpl(ReactiveMongoOperations template) {
        this.template = template;
    }

    private static final Duration CURRENT_WINDOW = Duration.ofDays(1);
    private static final DateTimeFormatter RSS_CALENDAR_DATE = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);
    private static final Comparator<PublishedEntry> PUBLICATION_ORDER =
            Comparator.comparing(PublishedEntry::publishedAt).reversed()
                    .thenComparing(item -> item.feed().id(), Comparator.nullsLast(Comparator.reverseOrder()));

    @Override
    public Flux<FeedHistoryEntry> latest(String nationId, String regionId, String cityId,
                                         String keyword, Instant asOf, Pageable pageable) {
        return timeline(matchingQuery(nationId, regionId, cityId, keyword), asOf, pageable, false);
    }

    @Override
    public Flux<FeedHistoryEntry> history(String nationId, String regionId, String cityId,
                                          String keyword, Instant asOf, Pageable pageable) {
        return timeline(matchingQuery(nationId, regionId, cityId, keyword), asOf, pageable, true);
    }

    private Flux<FeedHistoryEntry> timeline(Query query, Instant asOf, Pageable pageable, boolean history) {
        return Flux.defer(() -> {
            var now = Instant.now();
            var anchor = asOf == null ? now : asOf;
            if (anchor.isAfter(now)) return Flux.error(new IllegalArgumentException("asOf must not be in the future"));
            var cutoff = anchor.minus(CURRENT_WINDOW);
            var candidates = history ? query : latestCandidates(query, cutoff, anchor);
            var matches = template.find(candidates, FeedHistoryEntry.class)
                    .handle((FeedHistoryEntry feed, reactor.core.publisher.SynchronousSink<PublishedEntry> sink) -> {
                        var published = PublicationTime.parse(feed.article(), feed.rssItem());
                        if (published != null && (history ? published.isBefore(cutoff)
                                : !published.isBefore(cutoff) && !published.isAfter(anchor))) {
                            sink.next(new PublishedEntry(feed, published));
                        }
                    })
                    .sort(PUBLICATION_ORDER)
                    .map(PublishedEntry::feed);
            return paginate(matches, pageable);
        });
    }

    private Query latestCandidates(Query query, Instant cutoff, Instant anchor) {
        // A source's local calendar date can differ from UTC. Include every date that
        // any supported offset can produce, then let PublicationTime enforce the exact window.
        var firstDate = cutoff.atOffset(ZoneOffset.MIN).toLocalDate();
        var lastDate = anchor.atOffset(ZoneOffset.MAX).toLocalDate();
        var dates = firstDate.datesUntil(lastDate.plusDays(1))
                .flatMap(date -> Stream.of(Pattern.quote(date.toString()),
                        (date.getDayOfMonth() < 10 ? "0?" : "") + Pattern.quote(date.format(RSS_CALENDAR_DATE))))
                .collect(Collectors.joining("|"));
        var pattern = Pattern.compile("(?<![0-9])(?:" + dates + ")(?![0-9])", Pattern.CASE_INSENSITIVE);
        var publicationDate = new Criteria().orOperator(Criteria.where("rssItem.pubDate").regex(pattern),
                Criteria.where("article.publishedAt").regex(pattern));
        // Keep this OR separate from any existing keyword OR. The base Query can be reused on resubscription.
        return Query.of(query).addCriteria(new Criteria().andOperator(publicationDate));
    }

    @Override
    public Flux<FeedHistoryEntry> search(String nationId, String regionId, String cityId,
                                         String keyword, Pageable pageable) {
        return Flux.defer(() -> {
            var now = Instant.now();
            var cutoff = now.minus(CURRENT_WINDOW);
            var query = matchingQuery(nationId, regionId, cityId, keyword).with(pageable.getSort());
            // Legacy reads retain collection ordering, with publication filtering before paging.
            var matches = template.find(query, FeedHistoryEntry.class)
                    .filter(feed -> {
                        var published = PublicationTime.parse(feed.article(), feed.rssItem());
                        return published != null && !published.isBefore(cutoff) && !published.isAfter(now);
                    });
            return paginate(matches, pageable);
        });
    }

    private Flux<FeedHistoryEntry> paginate(Flux<FeedHistoryEntry> matches, Pageable pageable) {
        return pageable.isPaged()
                ? matches.skip(pageable.getOffset()).take(pageable.getPageSize()) : matches;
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

    private record PublishedEntry(FeedHistoryEntry feed, Instant publishedAt) { }
}
