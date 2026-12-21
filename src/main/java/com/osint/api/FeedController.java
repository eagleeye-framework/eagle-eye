package com.osint.api;

import com.osint.mapper.FeedMapper;
import com.osint.model.PublicationTime;
import com.osint.model.PublishedFeed;
import com.osint.model.SourceDefinition;
import com.osint.service.FeedService;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;

/** Queries stored observations and adds conservative, approximate event-city locations. */
@RestController
public class FeedController {
    private final FeedService service;
    private final FeedMapper mapper;

    public FeedController(FeedService service, FeedMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @GetMapping(value = "/api/feeds/latest", produces = MediaType.APPLICATION_JSON_VALUE)
    public Flux<PublishedFeed> latest(@RequestParam("nationId") String nationId,
                                      @RequestParam(value = "regionId", required = false) String regionId,
                                      @RequestParam(value = "cityId", required = false) String cityId,
                                      @RequestParam(value = "keyword", required = false) String keyword,
                                      @RequestParam(value = "asOf", required = false) Instant asOf,
                                      @RequestParam(value = "page", defaultValue = "0") int page,
                                      @RequestParam(value = "size", defaultValue = "10") int size) {
        if (nationId.isBlank() || (regionId != null && regionId.isBlank())
                || (cityId != null && cityId.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Area IDs must not be blank");
        }
        if (cityId != null && regionId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cityId requires regionId");
        }
        if (keyword != null && (keyword.isBlank() || keyword.length() > 200)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "keyword must contain 1 to 200 characters");
        }
        if (asOf != null && asOf.isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "asOf must not be in the future");
        }
        validatePagination(page, size);
        return service.retrieveTopLatestNews(nationId, regionId, cityId, keyword, asOf, page, size)
                .map(feed -> new PublishedFeed(mapper.toResponse(feed), PublicationTime.parse(
                        feed.article() != null ? feed.article().publishedAt()
                                : feed.rssItem() != null ? feed.rssItem().pubDate() : null)));
    }

    @GetMapping(value = "/api/feeds/search", produces = MediaType.APPLICATION_JSON_VALUE)
    public Flux<SourceDefinition> search(@RequestParam("keyword") String keyword,
                                         @RequestParam(value = "page", defaultValue = "0") int page,
                                         @RequestParam(value = "size", defaultValue = "20") int size) {
        if (keyword.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "keyword must not be blank");
        }
        validatePagination(page, size);
        return service.locateFeeds(service.searchFeeds(null, null, null, keyword, page, size).map(mapper::toResponse));
    }

    @GetMapping(value = "/api/feeds", produces = MediaType.APPLICATION_JSON_VALUE)
    public Flux<SourceDefinition> feeds(@RequestParam("nationId") String nationId,
                                         @RequestParam(value = "regionId", required = false) String regionId,
                                         @RequestParam(value = "cityId", required = false) String cityId,
                                         @RequestParam(value = "keyword", required = false) String keyword,
                                         @RequestParam(value = "page", defaultValue = "0") int page,
                                         @RequestParam(value = "size", defaultValue = "20") int size) {
        if (nationId.isBlank() || (regionId != null && regionId.isBlank())
                || (cityId != null && cityId.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Area IDs must not be blank");
        }
        if (cityId != null && regionId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cityId requires regionId");
        }
        if (keyword != null && keyword.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "keyword must not be blank");
        }
        validatePagination(page, size);
        return service.locateFeeds(service.searchFeeds(nationId, regionId, cityId, keyword, page, size)
                .map(mapper::toResponse));
    }

    private static void validatePagination(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page must be nonnegative and size between 1 and 100");
        }
    }
}
