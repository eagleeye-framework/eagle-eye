# Feed event-city contract

This optional additive field belongs to API `SourceDefinition`, not persisted history
or the Kafka RawReport contract. Feed JSON arrays, pagination and observation ordering
remain unchanged. Gateway carries it at `items[].observation.eventLocation`.

```json
{
  "eventLocation": {
    "placeId": "3103402",
    "name": "Bielsko-Biała",
    "countryCode": "pl",
    "latitude": 49.8224,
    "longitude": 19.0469,
    "precision": "CITY_CENTER",
    "evidence": {
      "field": "DESCRIPTION",
      "ruleId": "place-before-scheduled-event",
      "text": "W Bielsku-Białej odbyło się szkolenie."
    }
  }
}
```

Coordinates come from the imported GeoNames locality. They represent an approximate
city point, not an incident address. Evidence is a bounded excerpt from the existing
rule match's normalized text. Original titles and descriptions remain unchanged.

The owner-approved resolution policy reuses existing rules and aliases: prefer possible
event matches in descriptions, use titles as a fallback, and emit a marker only for a
single preferred city. Missing coordinates on another candidate do not remove ambiguity.
Only `POSSIBLE_EVENT_LOCATION` qualifies. `LOCAL_NEWS`, `MENTION` and negated locations
remain unlocated. No new recognition rules or incident relationships are introduced.

Candidates are imported localities explicitly covered by the configured rules file.
This initial coverage is incomplete. Missing rules, imports, coordinates or sufficient
evidence produce `eventLocation: null`; clients must also accept an absent field.
Never fall back to `requestedArea`, publisher geography, source coverage or the user's
selected city. The frontend converts explicit longitude/latitude to map order and
rejects malformed, unsupported or out-of-range location data without dropping the story.

The field is computed for each bounded response page, outside persistence, on a bounded
elastic scheduler because imported-place access is blocking. The existing seven-day
publication filter still determines feed inclusion. Selecting a marker preserves the
feed's country/search/cursor state and pans to city scale. Panning afterward does not
recenter on refresh. Live coverage nodes receive no invented geographic coordinates.

Regression definitions cover Bielsko-Biała/Bielsku-Białej, title fallback, description
priority, ambiguity, missing coordinates, negation, local-news-only matches, source
provenance, Gateway pass-through and marker pan/reset/mobile behavior. Tests are left
to the owner to run; compilation does not establish that these runtime checks passed.
