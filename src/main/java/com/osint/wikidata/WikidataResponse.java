package com.osint.wikidata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** Wikibase wbgetentities JSON; claims remain grouped by property identifier. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WikidataResponse(Map<String, Entity> entities, ApiError error) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Entity(String id, JsonNode missing, Map<String, List<Statement>> claims) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Statement(String id, String rank, Snak mainsnak) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Snak(String snaktype, String property, String datatype, DataValue datavalue) { }

    /** Values differ by property: GeoNames IDs are strings, while other claims can hold objects. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DataValue(String type, JsonNode value) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ApiError(String code, String info) { }
}
