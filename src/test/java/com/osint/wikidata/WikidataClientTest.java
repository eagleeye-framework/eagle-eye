package com.osint.wikidata;

import com.osint.wikidata.WikidataClient;
import com.osint.wikidata.WikidataProperties;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.util.unit.DataSize;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.Exceptions;
import reactor.core.publisher.Mono;
import static org.junit.jupiter.api.Assertions.*;

class WikidataClientTest {
    // Allow cold-start codec initialization; timeout behavior has its own test.
    private static final Duration RESPONSE_TIMEOUT = Duration.ofSeconds(10);

    @Test
    void sendsConfiguredRequestAndDecodesClaims() {
        var request = new AtomicReference<ClientRequest>();
        var client = client(exchange -> {
            request.set(exchange);
            return json("""
                    {"entities":{"Q123":{"id":"Q123","claims":{"P1566":[{
                    "rank":"normal","mainsnak":{"snaktype":"value","property":"P1566",
                    "datavalue":{"type":"string","value":"3177438"}}}]}}}}
                    """);
        }, RESPONSE_TIMEOUT);
        var result = client.getEntity("Q123").block();
        var query = UriComponentsBuilder.fromUri(request.get().url()).build().getQueryParams();
        assertEquals("wbgetentities", query.getFirst("action"));
        assertEquals("claims", query.getFirst("props"));
        assertEquals("Q123", query.getFirst("ids"));
        assertEquals("EagleEye-test/1.0", request.get().headers().getFirst("User-Agent"));
        assertEquals("3177438", result.entities().get("Q123").claims().get("P1566")
                .getFirst().mainsnak().datavalue().value().asString());
    }

    @Test
    void rejectsInvalidIdentifiersBeforeContactingUpstream() {
        var client = client(request -> { throw new AssertionError("Unexpected HTTP request"); }, RESPONSE_TIMEOUT);
        for (String id : new String[]{null, "", "Q0", "Q-1", "Q1|Q2", "../Q1"}) {
            assertThrows(IllegalArgumentException.class, () -> client.getEntity(id).block());
        }
    }

    @Test
    void propagatesHttpErrorsAndRejectsApiErrorsEmptyBodiesAndWrongEntities() {
        var unavailable = client(request -> Mono.just(ClientResponse.create(HttpStatus.SERVICE_UNAVAILABLE).build()), RESPONSE_TIMEOUT);
        var error = assertThrows(WebClientResponseException.class, () -> unavailable.getEntity("Q123").block());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        var empty = client(request -> Mono.just(ClientResponse.create(HttpStatus.OK).build()), RESPONSE_TIMEOUT);
        assertThrows(IllegalStateException.class, () -> empty.getEntity("Q123").block());
        var malformed = client(request -> json("{"), RESPONSE_TIMEOUT);
        assertThrows(org.springframework.core.codec.DecodingException.class, () -> malformed.getEntity("Q123").block());
        for (String body : new String[]{"{\"error\":{\"code\":\"badvalue\",\"info\":\"Invalid input\"}}",
                "{\"entities\":{\"Q456\":{\"id\":\"Q456\"}}}"}) {
            var client = client(request -> json(body), RESPONSE_TIMEOUT);
            assertThrows(IllegalStateException.class, () -> client.getEntity("Q123").block());
        }
    }

    @Test
    void leavesMissingEntityAndClaimInterpretationToTheService() {
        var client = client(request -> json("{\"entities\":{\"Q123\":{\"id\":\"Q123\",\"missing\":\"\"}}}"), RESPONSE_TIMEOUT);
        assertNotNull(client.getEntity("Q123").block().entities().get("Q123").missing());
    }

    @Test
    void appliesConfiguredTimeout() {
        var client = client(request -> Mono.never(), Duration.ofMillis(30));
        var error = assertThrows(RuntimeException.class, () -> client.getEntity("Q123").block(Duration.ofSeconds(2)));
        assertInstanceOf(TimeoutException.class, Exceptions.unwrap(error));
    }

    private Mono<ClientResponse> json(String body) {
        return Mono.just(ClientResponse.create(HttpStatus.OK).header("Content-Type", "application/json").body(body).build());
    }

    private WikidataClient client(ExchangeFunction exchange, Duration timeout) {
        var properties = new WikidataProperties(URI.create("https://www.wikidata.org/w/api.php"), "EagleEye-test/1.0", timeout,
                Map.of("action", "wbgetentities", "props", "claims", "format", "json", "formatversion", "2"),
                "P1566", DataSize.ofMegabytes(2));
        return new WikidataClient(WebClient.builder().exchangeFunction(exchange), properties);
    }
}
