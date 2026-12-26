package com.osint.wikipedia;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import reactor.core.publisher.Mono;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class WikipediaClientTest {
    @Test
    void requestsFullPlainTextAndDecodesAnArticleLargerThanTheDefaultBuffer() throws Exception {
        var text = "Opening paragraph.\n\nHistory\n\n" + "Historical detail. ".repeat(20_000);
        var payload = JsonMapper.builder().build().writeValueAsBytes(Map.of("query", Map.of("pages",
                List.of(Map.of("pageid", 12, "ns", 0, "title", "Example", "extract", text,
                        "pageimage", "Example.jpg", "thumbnail", Map.of(
                                "source", "https://example.org/thumbnail.jpg", "width", 960, "height", 640))))));
        assertTrue(payload.length > 256 * 1024);
        var request = new AtomicReference<URI>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/w/api.php", exchange -> {
            request.set(exchange.getRequestURI());
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=" + StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, payload.length);
            try (var body = exchange.getResponseBody()) {
                body.write(payload);
            }
        });
        server.start();
        try {
            var properties = properties("http://127.0.0.1:" + server.getAddress().getPort() + "/w/api.php");
            var result = new WikipediaClient(WebClient.builder(), properties).introduction(12).block();
            assertNotNull(result);
            assertEquals(text, result.query().pages().getFirst().extract());
            assertEquals("Example.jpg", result.query().pages().getFirst().pageimage());
            assertEquals("https://example.org/thumbnail.jpg", result.query().pages().getFirst().thumbnail().source());
            assertEquals(960, result.query().pages().getFirst().thumbnail().width());
            var parameters = UriComponentsBuilder.fromUri(request.get()).build().getQueryParams();
            assertFalse(parameters.containsKey("exintro"));
            assertEquals("1", parameters.getFirst("explaintext"));
            assertEquals("plain", parameters.getFirst("exsectionformat"));
            assertEquals("12", parameters.getFirst("pageids"));
            assertTrue(URLDecoder.decode(parameters.getFirst("prop"), StandardCharsets.UTF_8).contains("pageimages"));
            assertEquals("thumbnail|name", URLDecoder.decode(parameters.getFirst("piprop"), StandardCharsets.UTF_8));
            assertEquals("960", parameters.getFirst("pithumbsize"));
            assertEquals("free", parameters.getFirst("pilicense"));
            assertEquals(URI.create("https://commons.wikimedia.org/w/api.php"), properties.imageInfoEndpoint());
            assertEquals("imageinfo", properties.imageInfoParameters().get("prop"));
            assertTrue(properties.imageInfoParameters().get("iiprop").contains("extmetadata"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void requestsConfiguredFileMetadataAndPreservesRawCredits() throws Exception {
        var request = new AtomicReference<ClientRequest>();
        var builder = WebClient.builder().exchangeFunction(exchange -> {
            request.set(exchange);
            return Mono.just(ClientResponse.create(HttpStatus.OK)
                    .header("Content-Type", "application/json")
                    .body("""
                            {"query":{"pages":[{"pageid":21,"ns":6,"title":"File:Example.jpg",
                              "imagerepository":"local","imageinfo":[{
                                "url":"https://example.org/original.jpg",
                                "descriptionurl":"https://example.org/wiki/File:Example.jpg",
                                "extmetadata":{
                                  "Artist":{"value":"<b>Example creator</b>","source":"commons-desc-page"},
                                  "LicenseShortName":{"value":"CC BY 4.0"},
                                  "LicenseUrl":{"value":"https://creativecommons.org/licenses/by/4.0/"}
                                }}]}]}}
                            """).build());
        });
        var properties = properties("https://article.example.test/w/api.php");
        var response = new WikipediaClient(builder, properties).imageInfo("Piazza + cortile & città.jpg").block();
        var uri = request.get().url();
        assertEquals(properties.imageInfoEndpoint().getHost(), uri.getHost());
        var parameters = UriComponentsBuilder.fromUri(uri).build().getQueryParams();
        assertEquals("File:Piazza + cortile & città.jpg",
                URLDecoder.decode(parameters.getFirst("titles"), StandardCharsets.UTF_8));
        assertEquals("query", parameters.getFirst("action"));
        assertEquals("imageinfo", parameters.getFirst("prop"));
        assertEquals("url|size|mime|extmetadata",
                URLDecoder.decode(parameters.getFirst("iiprop"), StandardCharsets.UTF_8));
        assertEquals(properties.userAgent(), request.get().headers().getFirst("User-Agent"));
        assertNotNull(response);
        var metadata = response.query().pages().getFirst().imageinfo().getFirst().extmetadata();
        assertEquals("<b>Example creator</b>", metadata.get("Artist").value());
        assertEquals("CC BY 4.0", metadata.get("LicenseShortName").value());
    }

    @Test
    void rejectsMissingFilenamesBeforeMakingARequest() throws Exception {
        var builder = WebClient.builder().exchangeFunction(request -> {
            throw new AssertionError("Unexpected HTTP request");
        });
        var client = new WikipediaClient(builder, properties("https://article.example.test/w/api.php"));
        for (String fileName : new String[]{null, "", "  "}) {
            assertThrows(IllegalArgumentException.class, () -> client.imageInfo(fileName).block());
        }
    }

    private WikipediaProperties properties(String endpoint) throws Exception {
        var environment = new MockEnvironment()
                .withProperty("EAGLE_EYE_WIKIPEDIA_ENDPOINT", endpoint)
                .withProperty("EAGLE_EYE_WIKIPEDIA_TIMEOUT", "10s");
        for (var source : new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))) {
            environment.getPropertySources().addLast(source);
        }
        return Binder.get(environment).bind("eagle-eye.wikipedia", WikipediaProperties.class).get();
    }

}
