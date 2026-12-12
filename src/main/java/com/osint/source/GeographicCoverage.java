package com.osint.source;

import lombok.Builder;

/**
 * Source coverage metadata for future grouping of feeds by geographic area.
 * IDs are stable application-defined keys; no lookup or filtering is performed.
 * City coverage includes its region and nation, and region coverage includes
 * its nation, so feeds can be grouped at broader levels. A region ID is scoped
 * to its nation, and a city ID to its region and nation.
 *
 * @param scope coverage level; expected to be present
 * @param nationId nation key for CITY, REGION, or NATION; null for GLOBAL
 * @param regionId region key for CITY or REGION; null for NATION or GLOBAL
 * @param cityId city key for CITY; null for broader scopes
 */
@Builder
public record GeographicCoverage(
        GeographicScope scope,
        String nationId,
        String regionId,
        String cityId
) {
}
