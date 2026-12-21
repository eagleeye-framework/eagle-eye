package com.osint.mapper;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.model.SourceDefinition;
import com.osint.model.RawReport;
import com.osint.model.PublishedFeed;
import com.osint.model.PublicationTime;
import org.mapstruct.Mapping;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/** Pure projections between raw reports, stored history and API items. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface FeedMapper {
    /** Uses messageId as the history ID so redelivery saves the same observation. */
    @Mapping(target = "id", source = "messageId")
    FeedHistoryEntry toHistory(RawReport report);

    @Mapping(target = "eventLocation", ignore = true)
    SourceDefinition toResponse(FeedHistoryEntry entry);

    default PublishedFeed toPublishedResponse(SourceDefinition observation) {
        return new PublishedFeed(observation, PublicationTime.parse(observation.article(), observation.rssItem()));
    }
}
