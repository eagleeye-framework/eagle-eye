package com.osint.ingestion;

import java.util.concurrent.atomic.AtomicBoolean;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** A reusable deferred publisher; Spring subscribes at each scheduled firing. */
@Slf4j
public class FeedCollectionJob {
    private final FeedListener listener;
    private final FeedCollectionProperties properties;
    private final AtomicBoolean running = new AtomicBoolean();

    public FeedCollectionJob(FeedListener listener, FeedCollectionProperties properties) {
        this.listener = listener;
        this.properties = properties;
    }

    @Scheduled(cron = "${eagle-eye.collection.cron:0 0 * * * *}", zone = "${eagle-eye.collection.zone:UTC}")
    public Mono<Void> collect() {
        return Mono.using(() -> running.compareAndSet(false, true), acquired -> {
            if (!acquired) {
                log.info("Skipping collection because the previous run is still active");
                return Mono.empty();
            }
            return Flux.fromIterable(properties.targets())
                    .concatMap(target -> Mono.defer(() -> listener.feedsUpdate(target))
                            .timeout(properties.timeout())
                            .doOnNext(saved -> log.info("Collected {} observations for {}", saved.size(), target.requestedArea()))
                            .onErrorResume(error -> {
                                // HTTP exception messages can contain credential-bearing request URLs.
                                log.warn("Collection failed for {} ({})", target.requestedArea(), error.getClass().getSimpleName());
                                return Mono.empty();
                            }))
                    .then();
        }, acquired -> {
            if (acquired) running.set(false);
        }, true); // Release before downstream observes completion, including immediate resubscriptions.
    }
}
