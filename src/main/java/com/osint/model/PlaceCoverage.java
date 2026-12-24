package com.osint.model;

import java.util.List;

/** Coverage of the loaded marker rulebook against imported places, with bounded diagnostic samples. */
public record PlaceCoverage(String countryCode, String rulesSource, int configuredLocalities,
                            int importedLocalities, int missingLocalities, int invalidCoordinates,
                            List<String> missingIdSample, List<String> invalidCoordinateIdSample) { }
