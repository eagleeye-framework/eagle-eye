package com.osint.api;

import com.osint.db.model.Place;
import com.osint.service.PlaceService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

/** Searches place names; matching a place does not establish an event location. */
@RestController
public class PlaceController {
    private final PlaceService service;

    public PlaceController(PlaceService service) {
        this.service = service;
    }

    @GetMapping("/api/places/search")
    public Flux<Place> search(@RequestParam("keyword") String keyword,
                              @RequestParam(value = "page", defaultValue = "0") int page,
                              @RequestParam(value = "size", defaultValue = "20") int size) {
        if (keyword.isBlank() || page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid keyword or pagination");
        }
        var pageable = PageRequest.of(page, size, Sort.by("name", "geoId"));
        return Flux.defer(() -> Flux.fromIterable(service.search(keyword, pageable)))
                .subscribeOn(Schedulers.boundedElastic());
    }
}
