package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import java.time.Instant;
import org.springframework.data.domain.Pageable;
import reactor.core.publisher.Flux;

public interface FeedHistorySearch {
    /** Latest seven days, ordered by parsed publication time and observation ID descending. */
    Flux<FeedHistoryEntry> latest(String nationId, String regionId, String cityId,
                                  String keyword, Instant asOf, Pageable pageable);

    Flux<FeedHistoryEntry> search(String nationId, String regionId, String cityId,
                                  String keyword, Pageable pageable);
}
