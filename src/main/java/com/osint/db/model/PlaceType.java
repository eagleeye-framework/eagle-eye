package com.osint.db.model;

/** Geographic categories, not a fixed hierarchy; administrative structures vary by country. */
public enum PlaceType {
    COUNTRY,
    /** A major administrative area, such as a state, province or voivodeship. */
    REGION,
    COUNTY,
    DISTRICT,
    MUNICIPALITY,
    /** A populated place, including a city, town or village; separate from administrative areas. */
    LOCALITY
}
