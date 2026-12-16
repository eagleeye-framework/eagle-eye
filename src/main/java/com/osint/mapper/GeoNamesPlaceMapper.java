package com.osint.mapper;

import java.util.Arrays;
import java.util.List;

import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.geography.AdminKey;
import com.osint.geography.GeoNamesPlace;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import static com.osint.geography.GeoNamesCodes.*;

/** Projects a GeoNames row after its type and administrative parent are resolved. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface GeoNamesPlaceMapper {

    @Mapping(target = "aliases", source = "row.alternateNames")
    @Mapping(target = "adminKey", source = "row")
    @Mapping(target = "placeType", source = "placeType")
    @Mapping(target = "parentGeoId", source = "parentGeoId")
    Place toPlace(GeoNamesPlace row, PlaceType placeType, String parentGeoId);

    default AdminKey toAdminKey(GeoNamesPlace row) {
        if (row == null || !ADMINISTRATIVE_CLASS.equals(row.featureClass())
                || !List.of(ADMINISTRATIVE_LEVEL_1, ADMINISTRATIVE_LEVEL_2,
                        ADMINISTRATIVE_LEVEL_3, ADMINISTRATIVE_LEVEL_4).contains(row.featureCode())) {
            return null;
        }
        int level = row.featureCode().charAt(3) - '0';
        return new AdminKey(row.countryCode(), row.featureCode(), row.admin1Code(),
                level >= 2 ? row.admin2Code() : "", level >= 3 ? row.admin3Code() : "",
                level >= 4 ? row.admin4Code() : "");
    }

    /** Builds a key for the immediate supported administrative parent. */
    default AdminKey toParentAdminKey(GeoNamesPlace row, PlaceType type) {
        if (row == null || type == null || row.admin1Code() == null || row.admin1Code().isBlank()) {
            return null;
        }
        String feature = switch (type) {
            case COUNTY -> ADMINISTRATIVE_LEVEL_1;
            case MUNICIPALITY -> ADMINISTRATIVE_LEVEL_2;
            case LOCALITY -> row.admin3Code() != null && !row.admin3Code().isBlank() ? ADMINISTRATIVE_LEVEL_3
                    : row.admin2Code() != null && !row.admin2Code().isBlank() ? ADMINISTRATIVE_LEVEL_2
                    : ADMINISTRATIVE_LEVEL_1;
            default -> null;
        };
        if (feature == null || (!ADMINISTRATIVE_LEVEL_1.equals(feature)
                && (row.admin2Code() == null || row.admin2Code().isBlank()))) {
            return null;
        }
        return new AdminKey(row.countryCode(), feature, row.admin1Code(),
                ADMINISTRATIVE_LEVEL_1.equals(feature) ? "" : row.admin2Code(),
                ADMINISTRATIVE_LEVEL_3.equals(feature) ? row.admin3Code() : "", "");
    }

    default List<String> toAliases(String names) {
        return names == null || names.isEmpty() ? List.of() : Arrays.asList(names.split(","));
    }

    default Double toCoordinate(String value) {
        return value == null || value.isBlank() ? null : Double.valueOf(value);
    }
}
