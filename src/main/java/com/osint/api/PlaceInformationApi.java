package com.osint.api;

import com.osint.model.PlaceInformation;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import reactor.core.publisher.Mono;

/** Know-more endpoint definition only; no controller bean or provider client. */
public interface PlaceInformationApi {
    @GetMapping(value = "/api/places/{placeId}/about", produces = MediaType.APPLICATION_JSON_VALUE)
    Mono<PlaceInformation> knowMore(
            @PathVariable("placeId") String placeId,
            @RequestParam("nationId") String nationId,
            @RequestParam(value = "language", required = false) String language);
}
