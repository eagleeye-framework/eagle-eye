package com.osint.api;

import com.osint.model.PlaceCoverage;
import com.osint.service.FeedService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Operator diagnostic; keep this route on the internal network. */
@RestController
public class PlaceCoverageController {
    private final FeedService feeds;

    public PlaceCoverageController(FeedService feeds) {
        this.feeds = feeds;
    }

    @GetMapping("/internal/geonames/coverage")
    public Mono<PlaceCoverage> coverage() {
        return feeds.placeCoverage();
    }
}
