package com.osint.ingestion;

import com.osint.allnewsapi.AllNewsApiProperties;
import com.osint.mapper.FeedMapper;
import com.osint.model.AllNewsApiSearchRequest;
import com.osint.model.AllNewsApiSearchResponse;
import com.osint.model.FeedSearchRequest;
import com.osint.model.RequestedArea;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.service.FeedService;
import com.osint.source.SourceChannel;
import com.osint.source.PublisherClassification;
import org.springframework.stereotype.Component;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class FeedListener {

    private final WebClient webClient;
    private final AllNewsApiProperties properties;
    private final JsonMapper jsonMapper;
    private final FeedMapper mapper;
    private final FeedService service;

    public FeedListener(WebClient.Builder builder, AllNewsApiProperties properties,
                        JsonMapper jsonMapper, FeedMapper mapper, FeedService service) {
        this.webClient = builder.baseUrl(properties.baseUrl().toString()).build();
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.mapper = mapper;
        this.service = service;
    }

    /** Fetches and stores one page; does not follow pagination. */
    public Mono<List<FeedHistoryEntry>> feedsUpdate(FeedSearchRequest request) {
        return feedsUpdate(mapper.toAllNewsApiRequest(request), request.requestedArea());
    }

    /** Supports advanced provider filters while retaining independent area context. */
    public Mono<List<FeedHistoryEntry>> feedsUpdate(AllNewsApiSearchRequest request, RequestedArea requestedArea) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            return Mono.error(new IllegalStateException("Configure ALLNEWS_API_KEY before requesting news"));
        }
        return webClient.get()
                .uri(uri -> {
                    Map<String, Object> parameters = jsonMapper.convertValue(request, new TypeReference<>() {});
                    parameters.put("apikey", properties.apiKey());
                    uri.path("/search");
                    parameters.forEach((name, value) -> uri.queryParam(name, "{" + name + "}"));
                    return uri.build(parameters);
                })
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .bodyToMono(AllNewsApiSearchResponse.class)
                .retryWhen((Retry.backoff(1, Duration.ofSeconds(3600))
                        .maxBackoff(Duration.ofSeconds(5000))
                        .filter(e -> e instanceof RuntimeException)))
                .flatMap(response -> storeFeed(response, requestedArea));
    }

    private Mono<List<FeedHistoryEntry>> storeFeed(AllNewsApiSearchResponse response, RequestedArea requestedArea) {
        var feeds = mapper.toHistory(response, Instant.now(), SourceChannel.API,
                PublisherClassification.OFFICIAL, requestedArea);
        return service.storeFeed(feeds).collectList();
    }
}
