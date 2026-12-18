package com.osint.service;

import java.text.Normalizer;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.osint.db.model.Place;
import com.osint.db.repository.PlaceRepository;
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

    /** Prefers exact names and aliases, then tries common Polish spelling variants. */
    public List<Place> search(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            throw new IllegalArgumentException("keyword must not be blank");
        }
        String name = Normalizer.normalize(keyword.strip(), Normalizer.Form.NFC);
        String spelling = BETWEEN_WORDS.splitAsStream(name)
                .map(this::polishSpelling)
                .collect(Collectors.joining(WORD_SEPARATOR));
        var matches = repository.searchByNameOrAliases("\\A" + spelling + "\\z");
        var exact = matches.stream().filter(place -> name.equalsIgnoreCase(place.name())
                || (place.aliases() != null && place.aliases().stream().anyMatch(name::equalsIgnoreCase)))
                .toList();
        return exact.isEmpty() ? matches : exact;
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
