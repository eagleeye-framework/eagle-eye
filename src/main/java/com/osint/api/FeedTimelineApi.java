package com.osint.api;

import com.osint.model.PublishedFeed;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import reactor.core.publisher.Flux;

/** Timeline contracts; Latest is wired in FeedController, while History remains a definition. */
public interface FeedTimelineApi {

    /** Latest-publication read for the provisional top-news panel; no importance ranking. */
    @GetMapping(value = "/api/feeds/latest", produces = MediaType.APPLICATION_JSON_VALUE)
    Flux<PublishedFeed> latest(
            @RequestParam("nationId") String nationId,
            @RequestParam(value = "regionId", required = false) String regionId,
            @RequestParam(value = "cityId", required = false) String cityId,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "asOf", required = false) Instant asOf,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size);

    /** Proposed archive read; implementation must preserve the original stored observations. */
    @GetMapping(value = "/api/feeds/history", produces = MediaType.APPLICATION_JSON_VALUE)
    Flux<PublishedFeed> history(
            @RequestParam("nationId") String nationId,
            @RequestParam(value = "regionId", required = false) String regionId,
            @RequestParam(value = "cityId", required = false) String cityId,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "asOf", required = false) Instant asOf,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size);
}
