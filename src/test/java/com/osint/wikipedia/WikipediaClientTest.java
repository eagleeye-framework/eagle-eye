package com.osint.wikipedia;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class WikipediaClientTest {
    @Test
    void requestsFullPlainTextAndDecodesAnArticleLargerThanTheDefaultBuffer() throws Exception {
        var text = "Opening paragraph.\n\nHistory\n\n" + "Historical detail. ".repeat(20_000);
        var payload = JsonMapper.builder().build().writeValueAsBytes(Map.of("query", Map.of("pages",
                List.of(Map.of("pageid", 12, "ns", 0, "title", "Example", "extract", text)))));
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
            var environment = new MockEnvironment()
                    .withProperty("EAGLE_EYE_WIKIPEDIA_ENDPOINT", "http://127.0.0.1:" + server.getAddress().getPort() + "/w/api.php")
                    .withProperty("EAGLE_EYE_WIKIPEDIA_TIMEOUT", "10s");
            for (var source : new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))) {
                environment.getPropertySources().addLast(source);
            }
            var properties = Binder.get(environment).bind("eagle-eye.wikipedia", WikipediaProperties.class).get();
            var result = new WikipediaClient(WebClient.builder(), properties).introduction(12).block();
            assertNotNull(result);
            assertEquals(text, result.query().pages().getFirst().extract());
            var parameters = UriComponentsBuilder.fromUri(request.get()).build().getQueryParams();
            assertFalse(parameters.containsKey("exintro"));
            assertEquals("1", parameters.getFirst("explaintext"));
            assertEquals("plain", parameters.getFirst("exsectionformat"));
            assertEquals("12", parameters.getFirst("pageids"));
        } finally {
            server.stop(0);
        }
    }
}
