package com.osint.unit;

import com.osint.api.PlaceController;
import com.osint.db.repository.PlaceRepository;
import com.osint.service.PlaceService;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlaceControllerTest {
    @Test
    void searchesLiterallyAndRejectsInvalidRequests() {
        var calls = new AtomicInteger();
        var repository = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> {
                    assertEquals("searchByNameOrAliases", method.getName());
                    assertEquals("\\QKato.\\E", args[0]);
                    calls.incrementAndGet();
                    return List.of();
                });
        var client = WebTestClient.bindToController(new PlaceController(new PlaceService(repository))).build();

        client.get().uri("/api/places/search?keyword=Kato.").exchange()
                .expectStatus().isOk().expectBody().json("[]");
        assertEquals(1, calls.get());
        client.get().uri(java.net.URI.create("/api/places/search?keyword=%20")).exchange().expectStatus().isBadRequest();
        client.get().uri("/api/places/search?keyword=Kato&size=101").exchange().expectStatus().isBadRequest();
        assertEquals(1, calls.get());
    }
}
