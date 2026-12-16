package com.osint.api;

import com.osint.geography.GeoNamesPlaceReader;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/** Starts an instance's configured GeoNames import. */
@RestController
public class GeoNamesImportController {
    private final GeoNamesPlaceReader reader;

    public GeoNamesImportController(GeoNamesPlaceReader reader) {
        this.reader = reader;
    }

    @PostMapping("/internal/geonames/import")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> importPlaces() {
        return Mono.<Void>fromCallable(() -> {
            reader.read();
            return null;
        }).subscribeOn(Schedulers.boundedElastic());
    }
}
