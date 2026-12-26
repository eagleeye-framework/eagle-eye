package com.osint.support;

import com.osint.db.repository.PlaceRepository;
import com.osint.mapper.WikipediaPlaceMapper;
import com.osint.service.PlaceService;
import com.osint.wikidata.WikidataClient;
import com.osint.wikidata.WikidataProperties;
import com.osint.wikipedia.WikipediaClient;
import com.osint.wikipedia.WikipediaProperties;
import static org.mockito.Mockito.mock;

/** Existing registry tests must never contact encyclopedia providers. */
public final class PlaceServices {
    private PlaceServices() { }

    public static PlaceService withRepository(PlaceRepository repository) {
        return new PlaceService(repository, mock(WikipediaClient.class), mock(WikidataClient.class),
                mock(WikidataProperties.class), mock(WikipediaProperties.class), mock(WikipediaPlaceMapper.class));
    }
}
