package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.regex.Pattern;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.ReactiveMongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import reactor.core.publisher.Flux;

/** Combines collection-area filters and literal text search before Mongo pagination. */
public class FeedHistorySearchImpl implements FeedHistorySearch {
    private final ReactiveMongoOperations template;

    public FeedHistorySearchImpl(ReactiveMongoOperations template) {
        this.template = template;
    }

    @Override
    public Flux<FeedHistoryEntry> search(String nationId, String regionId, String cityId,
                                         String keyword, Pageable pageable) {
        var query = new Query().with(pageable);
        if (nationId != null) query.addCriteria(Criteria.where("requestedArea.nationId").is(nationId));
        if (regionId != null) query.addCriteria(Criteria.where("requestedArea.regionId").is(regionId));
        if (cityId != null) query.addCriteria(Criteria.where("requestedArea.cityId").is(cityId));
        query.addCriteria(Criteria.where("collectedAt").gte(Instant.now().minus(1, ChronoUnit.DAYS)));
        if (keyword != null) {
            String literal = Pattern.quote(keyword);
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("article.title").regex(literal, "i"),
                    Criteria.where("article.description").regex(literal, "i"),
                    Criteria.where("article.content").regex(literal, "i"),
                    Criteria.where("rssItem.title").regex(literal, "i"),
                    Criteria.where("rssItem.description").regex(literal, "i")));
        }
        return template.find(query, FeedHistoryEntry.class);
    }
}
