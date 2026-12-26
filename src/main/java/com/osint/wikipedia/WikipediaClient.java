package com.osint.wikipedia;

import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

@Component
@AllArgsConstructor
public class WikipediaClient {

    private final WebClient.Builder webClient;
    private final WikipediaProperties prop;

    public Mono<WikipediaResponse> search(String query){
        return webClient
                .build()
                .get()
                .uri(UriComponentsBuilder.fromUri(prop.endpoint())
                        .queryParams(MultiValueMap.fromSingleValue(prop.commonParameters()))
                        .queryParams(MultiValueMap.fromSingleValue(prop.searchParameters()))
                        .queryParam("srsearch", "{query}")
                        .encode()
                        .buildAndExpand(query)
                        .toUri())
                .header("User-Agent", prop.userAgent())
                .retrieve()
                .bodyToMono(WikipediaResponse.class)
                .timeout(prop.timeout());
    }

    public Mono<WikipediaResponse> introduction(long pageId) {
        return webClient
                .build()
                .get()
                .uri(UriComponentsBuilder.fromUri(prop.endpoint())
                        .queryParams(MultiValueMap.fromSingleValue(prop.commonParameters()))
                        .queryParams(MultiValueMap.fromSingleValue(prop.introductionParameters()))
                        .queryParam("pageids", "{pageId}")
                        .encode()
                        .buildAndExpand(pageId)
                        .toUri())
                .header("User-Agent", prop.userAgent())
                .retrieve()
                .bodyToMono(WikipediaResponse.class)
                .timeout(prop.timeout());
    }
}
