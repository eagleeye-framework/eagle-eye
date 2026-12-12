package com.osint.mapper;

import java.time.Instant;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.model.AllNewsApiArticle;
import com.osint.model.AllNewsApiSearchRequest;
import com.osint.model.FeedSearchRequest;
import com.osint.model.RequestedArea;
import com.osint.model.SourceDefinition;
import com.osint.source.PublisherClassification;
import com.osint.source.SourceChannel;
import org.mapstruct.Mapper;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/** Maps individual listener articles to history observations and stored observations to API items. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface FeedMapper {

    /**
     * Creates a new observation with a null Mongo ID. Supply collection time and
     * independently determined labels explicitly; unknown labels stay null.
     * requestedArea is the caller's search context, never an inferred event location
     * or the article's publisher geography. The complete article,
     * including unknown fields and upstream timestamp strings, is retained as supplied.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "article", source = "article")
    @Mapping(target = "collectedAt", source = "collectedAt")
    @Mapping(target = "channel", source = "channel")
    @Mapping(target = "publisherClassification", source = "publisherClassification")
    @Mapping(target = "requestedArea", source = "requestedArea")
    FeedHistoryEntry toHistory(AllNewsApiArticle article, Instant collectedAt,
                              SourceChannel channel, PublisherClassification publisherClassification,
                              RequestedArea requestedArea);

    /** Translate only search text; area IDs never become publisher-country/region filters. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "q", source = "query")
    @Mapping(target = "attributes", constant = "title,description,content")
    AllNewsApiSearchRequest toAllNewsApiRequest(FeedSearchRequest request);

    /** Projects stored fields into one API response item without database annotations. */
    SourceDefinition toResponse(FeedHistoryEntry entry);
}
