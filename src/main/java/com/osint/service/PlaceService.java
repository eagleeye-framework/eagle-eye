package com.osint.service;

import java.text.Normalizer;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.PlaceRepository;
import com.osint.geography.LocationRules;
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

    /** Bounded candidate set; no full-country locality or alias index is loaded. */
    List<Place> markerCandidates(LocationRules rules) {
        if (rules.localityAliases().isEmpty()) return List.of();
        return repository.findAllById(rules.localityAliases().keySet()).stream()
                .filter(place -> place.placeType() == PlaceType.LOCALITY)
                .filter(place -> rules.countryCode().equalsIgnoreCase(place.countryCode()))
                .toList();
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
