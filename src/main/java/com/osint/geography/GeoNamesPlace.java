package com.osint.geography;

import org.apache.commons.csv.CSVRecord;

/** A GeoNames country-file row, with the original tab-separated values preserved. */
public record GeoNamesPlace(
        String geoId, String name, String asciiName, String alternateNames,
        String latitude, String longitude, String featureClass, String featureCode,
        String countryCode, String alternateCountryCodes, String admin1Code,
        String admin2Code, String admin3Code, String admin4Code, String population,
        String elevation, String digitalElevation, String timeZone, String modificationDate
) {
    /** Maps the 19 columns of a parsed GeoNames country-file record in order. */
    public static GeoNamesPlace from(CSVRecord row) {
        if (row.size() != 19) {
            throw new IllegalArgumentException("Expected 19 GeoNames columns, got " + row.size());
        }
        return new GeoNamesPlace(row.get(0), row.get(1), row.get(2), row.get(3),
                row.get(4), row.get(5), row.get(6), row.get(7), row.get(8),
                row.get(9), row.get(10), row.get(11), row.get(12), row.get(13),
                row.get(14), row.get(15), row.get(16), row.get(17), row.get(18));
    }
}
