package com.osint.geography;

import lombok.Builder;

/**
 * Identifies an administrative area using GeoNames codes.
 * Administrative levels and their names vary by country; unused codes are empty strings.
 */
@Builder
public record AdminKey(
        String countryCode,
        String administrativeFeatureCode,
        String firstLevelCode,
        String secondLevelCode,
        String thirdLevelCode,
        String fourthLevelCode
) {
}
