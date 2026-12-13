package com.osint.db.model;

import java.time.Instant;

import com.osint.model.AllNewsApiArticle;
import com.osint.model.RequestedArea;
import com.osint.model.RssItem;
import com.osint.source.PublisherClassification;
import com.osint.source.SourceChannel;
import lombok.Builder;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One collected AllNewsAPI article snapshot, retaining original publisher fields.
 * Insert with a null ID to retain repeated observations of the same URL.
 * collectedAt is collection time, separate from the upstream publication string.
 * Channel and publisher classification are independent snapshot metadata. An
 * undetermined publisher classification stays null; the aggregator does not
 * establish an article publisher's classification or verify its claims.
 * requestedArea records the search that collected this snapshot, not where its
 * event happened. It may be null for observations without recorded search context.
 * No automatic timestamps, deduplication, or expiry policy are applied.
 */
@Builder
@Document(collection = "#{@environment.getProperty('eagle-eye.mongo.history-collection', 'feed_history_pl')}")
public record FeedHistoryEntry(
        @Id String id,
        RequestedArea requestedArea,
        Instant collectedAt,
        SourceChannel channel,
        PublisherClassification publisherClassification,
        AllNewsApiArticle article,
        RssItem rssItem
) {
    public FeedHistoryEntry(String id, RequestedArea requestedArea, Instant collectedAt, SourceChannel channel,
                            PublisherClassification publisherClassification, AllNewsApiArticle article) {
        this(id, requestedArea, collectedAt, channel, publisherClassification, article, null);
    }
}
