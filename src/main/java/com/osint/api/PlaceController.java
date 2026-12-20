package com.osint.api;

import com.osint.db.model.PlaceType;
import com.osint.model.PlaceLookupResult;
import com.osint.service.FeedService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

@RestController
public class PlaceController {
    private final FeedService service;
    private final String country;

    public PlaceController(FeedService service, @Value("${eagle-eye.geonames.country-code:pl}") String country) {
        this.service = service;
        this.country = country;
    }

    @GetMapping("/api/places")
    public Mono<PlaceLookupResult> places(@RequestParam("nationId") String nationId,
                                         @RequestParam("keyword") String keyword,
                                         @RequestParam(value = "type", defaultValue = "LOCALITY") PlaceType type,
                                         @RequestParam(value = "region", required = false) String region) {
        if (!country.equalsIgnoreCase(nationId) || !validName(keyword)
                || (region != null && (!validName(region) || type != PlaceType.LOCALITY))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid country, place name or region");
        }
        return service.lookupPlaces(nationId, keyword, type, region)
                .onErrorMap(IllegalArgumentException.class,
                        error -> new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage()));
    }

    private boolean validName(String name) {
        return name != null && !name.isBlank() && name.length() <= 200;
    }
}
