package com.osint.unit;

import com.osint.api.PlaceInformationController;
import com.osint.service.PlaceService;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.reactive.server.WebTestClient;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class PlaceInformationTimeoutTest {
    @Test
    void returnsGatewayTimeoutAndInterruptsAnUnfinishedLookup() throws Exception {
        var service = mock(PlaceService.class);
        var started = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(service.retrievePlaceInformation("3177438", "it", null)).thenAnswer(invocation -> {
            started.countDown();
            try {
                release.await();
                return null;
            } catch (InterruptedException error) {
                interrupted.countDown();
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Lookup interrupted", error);
            }
        });
        var client = WebTestClient.bindToController(
                new PlaceInformationController(service, "it", Duration.ofMillis(500)))
                .configureClient().responseTimeout(Duration.ofSeconds(5)).build();
        try {
            client.get().uri("/api/places/3177438/about?nationId=it").exchange()
                    .expectStatus().isEqualTo(504);
            assertTrue(started.await(1, TimeUnit.SECONDS));
            assertTrue(interrupted.await(1, TimeUnit.SECONDS));
        } finally {
            release.countDown();
        }
    }
}
