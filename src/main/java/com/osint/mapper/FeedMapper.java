package com.osint.mapper;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.model.SourceDefinition;
import com.osint.model.RawReport;
import org.mapstruct.Mapping;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/** Pure projections between raw reports, stored history and API items. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface FeedMapper {
    /** Creates a new history observation; transport identifiers are not stored by this entity. */
    @Mapping(target = "id", ignore = true)
    FeedHistoryEntry toHistory(RawReport report);

    SourceDefinition toResponse(FeedHistoryEntry entry);
}
