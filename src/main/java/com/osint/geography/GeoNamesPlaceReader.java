package com.osint.geography;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Reader skeleton for an instance's local GeoNames country file. */
@Component
public class GeoNamesPlaceReader {

    @Value("${eagle-eye.geonames.file:}")
    private String filePath;

    @Value("${eagle-eye.geonames.country-code:pl}")
    private String countryCode;

    /**
     * Entry point for reading supported places from the configured file path.
     * The file and country come from this instance's environment configuration.
     * Reading and import logic remain to be implemented.
     *
     * @throws IOException if reading the configured file fails
     */
    public void read() throws IOException {
        // TODO: Read the instance's configured GeoNames file.
    }
}
