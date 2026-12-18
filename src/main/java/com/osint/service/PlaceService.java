package com.osint.service;

import java.util.List;
import java.util.regex.Pattern;

import com.osint.db.model.Place;
import com.osint.db.repository.PlaceRepository;
import org.springframework.stereotype.Service;

@Service
public class PlaceService {
    private final PlaceRepository repository;

    public PlaceService(PlaceRepository repository) {
        this.repository = repository;
    }

    /** Returns all localities whose name or alias equals the keyword, ignoring case. */
    public List<Place> search(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            throw new IllegalArgumentException("keyword must not be blank");
        }
        return repository.searchByNameOrAliases("\\A" + Pattern.quote(keyword) + "\\z");
    }
}
