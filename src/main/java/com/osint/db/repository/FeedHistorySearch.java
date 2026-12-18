package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import org.springframework.data.domain.Pageable;
import reactor.core.publisher.Flux;

public interface FeedHistorySearch {
    Flux<FeedHistoryEntry> search(String nationId, String regionId, String cityId,
                                  String keyword, Pageable pageable);
}
