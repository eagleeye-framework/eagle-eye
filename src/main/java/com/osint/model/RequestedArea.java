package com.osint.model;

import com.osint.source.GeographicScope;
import lombok.Builder;

/**
 * Area selected for a feed search, retained as collection context only.
 * This is neither configured-source coverage nor an article's event location.
 * IDs are stable application place keys, not provider filters or search terms.
 * CITY includes nation, region and city IDs; REGION includes nation and region;
 * NATION includes nation; GLOBAL has no area IDs. Region and city IDs are scoped
 * by their parents. Place resolution and validation belong to the caller.
 */
@Builder
public record RequestedArea(
        GeographicScope scope,
        String nationId,
        String regionId,
        String cityId
) {
}
