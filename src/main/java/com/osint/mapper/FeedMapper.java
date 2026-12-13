package com.osint.mapper;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.model.SourceDefinition;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/** Projects stored history into API items; no acquisition or transport processing. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface FeedMapper {
    SourceDefinition toResponse(FeedHistoryEntry entry);
}
