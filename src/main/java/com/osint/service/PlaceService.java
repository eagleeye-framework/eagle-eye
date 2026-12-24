package com.osint.service;

import java.text.Normalizer;
import java.util.List;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.PlaceRepository;
import com.osint.geography.LocationRules;
import com.osint.model.PlaceLookupResult;
import com.osint.model.PlaceCoverage;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
public class PlaceService {
    private static final String WORD_SEPARATOR = "[\\s\\p{Zs}\\-‐‑]+";
    private static final Pattern BETWEEN_WORDS = Pattern.compile(
            "(?<=[\\p{L}\\p{M}\\p{N}])" + WORD_SEPARATOR + "(?=[\\p{L}\\p{N}])");

    private final PlaceRepository repository;

    public PlaceService(PlaceRepository repository) {
        this.repository = repository;
    }

    /** Resolves imported names of any supported place type without inventing event geography. */
    public PlaceLookupResult lookup(String country, String keyword, PlaceType type, String region, LocationRules rules) {
        var countryCode = country.toUpperCase(Locale.ROOT);
        var pattern = namePattern(Normalizer.normalize(keyword.strip(), Normalizer.Form.NFC));
        var parents = new HashMap<String, Optional<Place>>();
        String regionId = null;
        if (region != null) {
            try (var regions = repository.streamForLookup(countryCode, PlaceType.REGION,
                    namePattern(Normalizer.normalize(region.strip(), Normalizer.Form.NFC)), Sort.by("geoId"))) {
                var candidates = regions.limit(2).toList();
                if (candidates.size() != 1) {
                    throw new IllegalArgumentException("Region could not be resolved uniquely; refine the region");
                }
                regionId = candidates.getFirst().geoId();
            }
        }
        var configured = new ArrayList<Place>();
        if (type == PlaceType.LOCALITY && rules != null && country.equalsIgnoreCase(rules.countryCode())) {
            var compiled = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            var ids = rules.localityAliases().entrySet().stream()
                    .filter(entry -> Stream.concat(entry.getValue().keywords().stream(), entry.getValue().mentions().stream())
                            .anyMatch(alias -> compiled.matcher(alias).matches()))
                    .map(Map.Entry::getKey).toList();
            if (!ids.isEmpty()) repository.findAllById(ids).forEach(configured::add);
        }
        var scope = regionId;
        var seen = new HashSet<String>();
        List<Place> matches;
        try (var direct = repository.streamForLookup(countryCode, type, pattern, Sort.by("name", "geoId"))) {
            matches = Stream.concat(direct, configured.stream())
                    .filter(place -> country.equalsIgnoreCase(place.countryCode()) && place.placeType() == type)
                    .filter(place -> place.geoId() != null && !place.geoId().isBlank())
                    .filter(place -> scope == null || ancestors(place, parents).stream()
                            .anyMatch(parent -> scope.equals(parent.geoId())))
                    .filter(place -> seen.add(place.geoId())).limit(21).toList();
        }
        return new PlaceLookupResult(matches.stream().limit(20).map(place -> {
            var coordinates = place.latitude() != null && place.longitude() != null
                    && Double.isFinite(place.latitude()) && Double.isFinite(place.longitude())
                    && Math.abs(place.latitude()) <= 90 && Math.abs(place.longitude()) <= 180;
            var context = ancestors(place, parents).stream()
                    .filter(parent -> parent.placeType() != PlaceType.COUNTRY)
                    .map(Place::name).filter(java.util.Objects::nonNull).distinct().toList();
            return new PlaceLookupResult.Match(place.geoId(), place.name(), country.toLowerCase(Locale.ROOT), type,
                    coordinates ? place.latitude() : null, coordinates ? place.longitude() : null, context);
        }).toList(), matches.size() > 20);
    }

    private List<Place> ancestors(Place place, Map<String, Optional<Place>> cache) {
        var result = new ArrayList<Place>();
        var visited = new HashSet<String>();
        visited.add(place.geoId());
        var parentId = place.parentGeoId();
        while (parentId != null && visited.add(parentId) && result.size() < 8) {
            var parent = cache.computeIfAbsent(parentId, repository::findById).orElse(null);
            if (parent == null || !place.countryCode().equalsIgnoreCase(parent.countryCode())) break;
            result.add(parent);
            parentId = parent.parentGeoId();
        }
        return result;
    }

    /** Bounded candidate set; no full-country locality or alias index is loaded. */
    List<Place> markerCandidates(LocationRules rules) {
        if (rules.localityAliases().isEmpty()) return List.of();
        return repository.findAllById(rules.localityAliases().keySet()).stream()
                .filter(place -> place.placeType() == PlaceType.LOCALITY)
                .filter(place -> rules.countryCode().equalsIgnoreCase(place.countryCode()))
                .toList();
    }

    PlaceCoverage coverage(LocationRules rules, String source) {
        var places = markerCandidates(rules);
        var imported = places.stream().map(Place::geoId).collect(Collectors.toSet());
        var missing = rules.localityAliases().keySet().stream()
                .filter(id -> !imported.contains(id)).sorted().toList();
        var invalid = places.stream().filter(place -> place.latitude() == null || place.longitude() == null
                        || !Double.isFinite(place.latitude()) || !Double.isFinite(place.longitude())
                        || Math.abs(place.latitude()) > 90 || Math.abs(place.longitude()) > 180)
                .map(Place::geoId).sorted().toList();
        return new PlaceCoverage(rules.countryCode().toLowerCase(Locale.ROOT), source,
                rules.localityAliases().size(), places.size(), missing.size(), invalid.size(),
                missing.stream().limit(20).toList(), invalid.stream().limit(20).toList());
    }

    /** Prefers exact names and aliases, then tries common Polish spelling variants. */
    public List<Place> search(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            throw new IllegalArgumentException("keyword must not be blank");
        }
        String name = Normalizer.normalize(keyword.strip(), Normalizer.Form.NFC);
        var matches = repository.searchByNameOrAliases(namePattern(name));
        var exact = matches.stream().filter(place -> name.equalsIgnoreCase(place.name())
                || (place.aliases() != null && place.aliases().stream().anyMatch(name::equalsIgnoreCase)))
                .toList();
        return exact.isEmpty() ? matches : exact;
    }

    /** Adds a uniquely configured locality to any matches from the places collection. */
    List<Place> includeConfiguredAlias(String keyword, LocationRules rules, List<Place> matches) {
        if (rules.localityAliases().isEmpty()) {
            return matches;
        }
        String name = Normalizer.normalize(keyword.strip(), Normalizer.Form.NFC);
        var pattern = Pattern.compile(namePattern(name), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        var ids = rules.localityAliases().entrySet().stream()
                .filter(entry -> Stream.concat(entry.getValue().keywords().stream(), entry.getValue().mentions().stream())
                        .anyMatch(alias -> pattern.matcher(alias).matches()))
                .map(Map.Entry::getKey)
                .limit(2)
                .toList();
        if (ids.size() != 1 || matches.stream().anyMatch(place -> ids.getFirst().equals(place.geoId()))) {
            return matches;
        }
        var configuredPlace = repository.findById(ids.getFirst())
                .filter(place -> place.placeType() == PlaceType.LOCALITY);
        return Stream.concat(matches.stream(), configuredPlace.stream()).toList();
    }

    private String namePattern(String name) {
        String spelling = BETWEEN_WORDS.splitAsStream(name)
                .map(this::polishSpelling)
                .collect(Collectors.joining(WORD_SEPARATOR));
        return "\\A" + spelling + "\\z";
    }

    private String polishSpelling(String word) {
        return word.codePoints().mapToObj(character -> switch (Character.toLowerCase(character)) {
            case 'a' -> "[aą]";
            case 'c' -> "[cć]";
            case 'e' -> "[eę]";
            case 'l' -> "[lł]";
            case 'n' -> "[nń]";
            case 'o' -> "[oó]";
            case 's' -> "[sś]";
            case 'z' -> "[zźż]";
            default -> Pattern.quote(Character.toString(character));
        }).collect(Collectors.joining());
    }
}
