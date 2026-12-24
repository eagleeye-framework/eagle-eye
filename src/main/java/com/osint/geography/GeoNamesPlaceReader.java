package com.osint.geography;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.PlaceRepository;
import com.osint.mapper.GeoNamesPlaceMapper;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static java.nio.file.Files.newBufferedReader;
import static com.osint.geography.GeoNamesCodes.*;

/** Imports an instance's local GeoNames country file, including its source coordinates. */
@Component
public class GeoNamesPlaceReader {

    @Value("${eagle-eye.geonames.file:}")
    private String filePath;

    @Value("${eagle-eye.geonames.country-code:pl}")
    private String countryCode;

    private final GeoNamesPlaceMapper mapper;
    private final PlaceRepository repository;

    public GeoNamesPlaceReader(GeoNamesPlaceMapper mapper, PlaceRepository repository) {
        this.mapper = mapper;
        this.repository = repository;
    }

    /**
     * Entry point for reading supported places from the configured file path.
     * The file and country come from this instance's environment configuration.
     * Administrative areas are stored before localities so parents can be resolved.
     *
     * @throws IOException if reading the configured file fails
     */

    private static final List<PlaceType> types = List.of(PlaceType.COUNTRY, PlaceType.REGION, PlaceType.COUNTY,
            PlaceType.MUNICIPALITY, PlaceType.LOCALITY);

    public void read() throws IOException {
        for (var type : types) {
            try (Reader in = newBufferedReader(Path.of(filePath), StandardCharsets.UTF_8);
                 CSVParser parser = createFormat().parse(in)) {
                parser.stream().map(this::mapGeoPlaces)
                        .filter(place -> countryCode.equalsIgnoreCase(place.countryCode()))
                        .filter(place -> type == determinePlaceType(place))
                        .forEach(this::mapAndStorePlace);
            }
        }
    }

    private PlaceType determinePlaceType(GeoNamesPlace place){
        if (POPULATED_PLACE_CLASS.equals(place.featureClass())) {
            return PlaceType.LOCALITY;
        }
        if (!ADMINISTRATIVE_CLASS.equals(place.featureClass()) || place.featureCode() == null) {
            return null;
        }
        return switch (place.featureCode()) {
            case COUNTRY -> PlaceType.COUNTRY;
            case ADMINISTRATIVE_LEVEL_1 -> PlaceType.REGION;
            case ADMINISTRATIVE_LEVEL_2 -> PlaceType.COUNTY;
            case ADMINISTRATIVE_LEVEL_3 -> PlaceType.MUNICIPALITY;
            default -> null;
        };
    }

    /** Finds the ID for a resolved administrative parent key. */
    private Optional<String> findParentGeoId(AdminKey parentKey) {
        return repository.findByAdminKey(parentKey)
                .map(Place::geoId);
    }

    private GeoNamesPlace mapGeoPlaces(CSVRecord record){
        return GeoNamesPlace.from(record);
    }

    private void mapAndStorePlace(GeoNamesPlace place){
        var placeType = determinePlaceType(place);
        if (placeType == null) {
            return;
        }
        var parentKey = mapper.toParentAdminKey(place, placeType);
        var parentId = parentKey == null ? null : findParentGeoId(parentKey).orElse(null);
        repository.save(mapper.toPlace(place, placeType, parentId));
    }

    private CSVFormat createFormat(){
        return CSVFormat.TDF.builder().get();
    }
}
