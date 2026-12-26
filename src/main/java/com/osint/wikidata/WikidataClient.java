package com.osint.wikidata;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

/** Retrieves Wikidata entity claims for verification by the place service. */
@Component
public class WikidataClient {
    private final WebClient webClient;
    private final WikidataProperties properties;

    public WikidataClient(WebClient.Builder builder, WikidataProperties properties) {
        this.webClient = builder.clone()
                .codecs(codecs -> codecs.defaultCodecs()
                        .maxInMemorySize(Math.toIntExact(properties.maxInMemorySize().toBytes())))
                .build();
        this.properties = properties;
    }

    /** Missing entities retain their source marker; API and transport failures propagate. */
    public Mono<WikidataResponse> getEntity(String entityId) {
        return Mono.defer(() -> {
            if (entityId == null || !entityId.matches("Q[1-9][0-9]*")) {
                return Mono.error(new IllegalArgumentException("A Wikidata Q identifier is required"));
            }
            var uri = UriComponentsBuilder.fromUri(properties.endpoint())
                    .queryParams(MultiValueMap.fromSingleValue(properties.parameters()))
                    .replaceQueryParam("ids", "{entityId}")
                    .encode()
                    .buildAndExpand(entityId)
                    .toUri();
            return webClient.get()
                    .uri(uri)
                    .accept(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.USER_AGENT, properties.userAgent())
                    .retrieve()
                    .bodyToMono(WikidataResponse.class)
                    .switchIfEmpty(Mono.error(new IllegalStateException("Wikidata returned an empty body")))
                    .map(response -> {
                        if (response.error() != null) {
                            throw new IllegalStateException("Wikidata API error: " + response.error().code());
                        }
                        if (response.entities() == null || response.entities().get(entityId) == null) {
                            throw new IllegalStateException("Wikidata response did not contain the requested entity");
                        }
                        return response;
                    });
        }).timeout(properties.timeout());
    }
}
