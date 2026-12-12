package com.osint.ingestion;

import com.osint.allnewsapi.AllNewsApiProperties;
import com.osint.model.AllNewsApiSearchRequest;
import com.osint.model.AllNewsApiSearchResponse;
import org.springframework.stereotype.Component;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.Map;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class FeedListener {

    private final WebClient webClient;
    private final AllNewsApiProperties properties;
    private final JsonMapper jsonMapper;

    public FeedListener(WebClient.Builder builder, AllNewsApiProperties properties,
                        JsonMapper jsonMapper) {
        this.webClient = builder.baseUrl(properties.baseUrl().toString()).build();
        this.properties = properties;
        this.jsonMapper = jsonMapper;
    }

    public Mono<AllNewsApiSearchResponse> feedsUpdate(AllNewsApiSearchRequest request) {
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
                        .filter(e -> e instanceof RuntimeException)));
    }
}
