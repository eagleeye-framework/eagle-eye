package com.osint.ingestion;

import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** A reusable deferred publisher; Spring subscribes at each scheduled firing. */
public class FeedCollectionJob {
    private static final Logger log = LoggerFactory.getLogger(FeedCollectionJob.class);
    private final FeedListener listener;
    private final FeedCollectionProperties properties;
    private final AtomicBoolean running = new AtomicBoolean();

    public FeedCollectionJob(FeedListener listener, FeedCollectionProperties properties) {
        this.listener = listener;
        this.properties = properties;
    }

    @Scheduled(cron = "${eagle-eye.collection.cron:0 0 * * * *}", zone = "${eagle-eye.collection.zone:UTC}")
    public Mono<Void> collect() {
        return Mono.defer(() -> {
            if (!running.compareAndSet(false, true)) {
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
                    .then()
                    .doFinally(signal -> running.set(false));
        });
    }
}
