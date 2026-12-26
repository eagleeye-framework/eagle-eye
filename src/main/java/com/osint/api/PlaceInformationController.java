package com.osint.api;

import com.osint.model.PlaceInformation;
import com.osint.service.PlaceService;
import java.util.NoSuchElementException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@RestController
public class PlaceInformationController implements PlaceInformationApi {
    private final PlaceService service;
    private final String country;
    private final Duration timeout;

    public PlaceInformationController(PlaceService service,
                                      @Value("${eagle-eye.geonames.country-code:pl}") String country,
                                      @Value("${eagle-eye.place-information.timeout}") Duration timeout) {
        this.service = service;
        this.country = country;
        this.timeout = timeout;
    }

    @Override
    public Mono<PlaceInformation> knowMore(String placeId, String nationId, String language) {
        if (!country.equalsIgnoreCase(nationId)) {
            return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid country"));
        }
        return Mono.fromCallable(() -> service.retrievePlaceInformation(placeId, nationId, language))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(timeout, Mono.error(new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT,
                        "Place information lookup timed out")))
                .onErrorMap(IllegalArgumentException.class,
                        error -> new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage()))
                .onErrorMap(NoSuchElementException.class,
                        error -> new ResponseStatusException(HttpStatus.NOT_FOUND, error.getMessage()))
                .onErrorMap(error -> !(error instanceof ResponseStatusException),
                        error -> new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                                "Place information is temporarily unavailable", error));
    }
}
