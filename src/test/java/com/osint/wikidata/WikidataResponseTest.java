package com.osint.wikidata;

import com.osint.wikidata.WikidataResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class WikidataResponseTest {
    @Test
    void preservesStringAndObjectClaimsAndUnavailableValuesForServiceValidation() {
        var response = JsonMapper.builder().build().readValue("""
                {"entities":{"Q123": {"id":"Q123","type":"item","claims":{
                  "P1566":[
                    {"rank":"normal","mainsnak":{"snaktype":"value","property":"P1566",
                      "datatype":"external-id","datavalue":{"type":"string","value":"3177438"}}},
                    {"rank":"deprecated","mainsnak":{"snaktype":"novalue","property":"P1566"}}],
                  "P31":[{"rank":"normal","mainsnak":{"snaktype":"value","property":"P31",
                    "datavalue":{"type":"wikibase-entityid","value":{"entity-type":"item","id":"Q456"}}}}]
                }},"Q999":{"id":"Q999","missing":""}},"success":1}
                """, WikidataResponse.class);
        var claims = response.entities().get("Q123").claims();
        assertEquals("3177438", claims.get("P1566").getFirst().mainsnak().datavalue().value().asString());
        assertEquals("deprecated", claims.get("P1566").get(1).rank());
        assertNull(claims.get("P1566").get(1).mainsnak().datavalue());
        assertEquals("Q456", claims.get("P31").getFirst().mainsnak().datavalue().value().get("id").asString());
        assertNotNull(response.entities().get("Q999").missing());
    }
}
