package com.osint.wikipedia;

import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

@Component
public class WikipediaClient {

    private final WebClient webClient;
    private final WikipediaProperties prop;

    public WikipediaClient(WebClient.Builder builder, WikipediaProperties prop) {
        this.webClient = builder.clone()
                .codecs(codecs -> codecs.defaultCodecs()
                        .maxInMemorySize(Math.toIntExact(prop.maxInMemorySize().toBytes())))
                .build();
        this.prop = prop;
    }

    public Mono<WikipediaResponse> search(String query){
        return webClient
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

    /** Retrieves file metadata for the bare filename returned in pageimage. */
    public Mono<WikipediaResponse> imageInfo(String fileName) {
        return Mono.defer(() -> {
            if (fileName == null || fileName.isBlank()) {
                return Mono.error(new IllegalArgumentException("An image filename is required"));
            }
            return webClient.get()
                    .uri(UriComponentsBuilder.fromUri(prop.imageInfoEndpoint())
                            .queryParams(MultiValueMap.fromSingleValue(prop.commonParameters()))
                            .queryParams(MultiValueMap.fromSingleValue(prop.imageInfoParameters()))
                            .queryParam("titles", "{title}")
                            .encode()
                            .buildAndExpand("File:" + fileName)
                            .toUri())
                    .header("User-Agent", prop.userAgent())
                    .retrieve()
                    .bodyToMono(WikipediaResponse.class)
                    .timeout(prop.timeout());
        });
    }
}
