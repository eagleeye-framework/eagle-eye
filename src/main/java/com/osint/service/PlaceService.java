package com.osint.service;

import java.util.List;
import java.util.regex.Pattern;

import com.osint.db.model.Place;
import com.osint.db.repository.PlaceRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class PlaceService {
    @Value("${eagle-eye.location-rules.file:}")
    private String locationRulesFile;

    private final PlaceRepository repository;

    public PlaceService(PlaceRepository repository) {
        this.repository = repository;
    }

    /** Finds candidate places by a literal substring of their name or aliases. */
    public List<Place> search(String keyword, Pageable pageable) {
        if (keyword == null || keyword.isBlank()) {
            throw new IllegalArgumentException("keyword must not be blank");
        }
        return repository.searchByNameOrAliases(Pattern.quote(keyword), pageable);
    }
}
