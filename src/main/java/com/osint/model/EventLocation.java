package com.osint.model;

/** A possible event city, with approximate registry coordinates and matching evidence. */
public record EventLocation(
        String placeId,
        String name,
        String countryCode,
        double latitude,
        double longitude,
        Precision precision,
        Evidence evidence
) {
    public enum Precision { CITY_CENTER }
    public enum Field { TITLE, DESCRIPTION }
    public record Evidence(Field field, String ruleId, String text) { }
}
