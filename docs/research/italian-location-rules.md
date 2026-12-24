# Italian location rules and aliases

The owner requested Italian parsing and aliases after approving the conservative
live-marker policy. `italy-event-location-rules.json` uses the existing LocationRules
schema and FeedService matcher; no new recognition engine is introduced.

## Coverage and provenance

The file contains 23 ordered rules and 17,445 configured name forms for 8,374 imported
Italian locality IDs across all 20 GeoNames first-level administrative groups.
Names/IDs were sourced from the free [GeoNames Italy dump](https://download.geonames.org/export/dump/IT.zip)
on 20 December 2026. GeoNames data is CC BY 4.0 and supplied without an accuracy guarantee:
https://download.geonames.org/export/dump/readme.txt.

Country-file SHA-256: `8ea39ab5150a9984216f8c8dbb35363945dbc7e466ec011a91eecd1f407428d2`.

The 24 December expansion selects all PPLC/PPLA/PPLA2/PPLA3 seats in the owner's
existing IT.txt snapshot and retains previously reviewed aliases. GeoNames contains
historical/duplicate municipal-seat records: this count is not a current ISTAT
municipality count. Other PPL/PPLX settlements and quarters are not automatically
promoted. This is finite source coverage, not every possible Italian locality.
[The provenance table](italian-locality-alias-provenance.tsv) records every selected ID,
name, feature code, snapshot population and configured-form count. Coordinates are
not copied into the rule file: live coordinates always come from imported places.

Configured forms retain sourced Latin-script names, with case-insensitive duplicates,
short noncanonical abbreviations and non-name symbols omitted. Imported aliases
remain available independently. Straight/curly apostrophe spellings are equivalent
configured forms. Examples include Roma/Rome, Milano/Milan/Mailand, Torino/Turin,
Firenze/Florence, Napoli/Naples, Venezia/Venice, Genova/Genoa, Bolzano/Bozen,
Forlì/Forli and L'Aquila/L’Aquila/Aquila. Historical or foreign source names are aliases,
not proof of a current event. The shared shorthand `Reggio` is deliberately configured
for both Reggio Emilia and Reggio Calabria, so it cannot produce a unique marker.

Do not invent demonyms or treat `milanese`, `romano` or a metropolitan adjective as
an exact city-name alias. Regions, provinces, institutions and alert-zone codes are
not converted to city IDs. Missing imports never create invented city coordinates.

## Matching behavior

Explicit incidents and event venues can produce POSSIBLE_EVENT_LOCATION, for example
`Incendio a Roma`, `A Milano si è verificato un incidente`, `Torino, incendio...`,
`Conferenza a Firenze` and `A Bologna si è tenuta una riunione`. Locale `it` sentence
splitting, whole-name capture boundaries and existing Unicode pattern flags apply.

Negations and cancelled events come first for the same captured occurrence. Origins,
residences, institutions and destinations remain MENTION. A generic `Roma: ...` heading
is LOCAL_NEWS, not an event marker. Description-supported possible-event cities take
priority, then titles; competing preferred IDs remain unresolved. These are possible
city locations, not proof of an exact incident address or active alert. National
political reporting is not assigned to Rome merely because government institutions
are based there.

The fixture examples and `ItalianLocationRulesTest` cover incident/event wording,
negation, cancellation, institutions, aliases, title/description priority and ambiguous
Reggio. Test suites are left for the owner to run. JSON and regex compilation checks
validate syntax, not the semantic correctness of every rule or alias.

## Refresh and deployment

The rulebook is now bundled in the JAR. Leave `EAGLE_EYE_LOCATION_RULES_FILE` empty
for the deployed country defaults, or explicitly maintain the host JSON override.
The Italy instance still requires `EAGLE_EYE_NATION_ID=it`, a readable IT.txt at
`EAGLE_EYE_GEONAMES_FILE`, and the explicit internal import. See
[coverage diagnostics and operator commands](locality-coverage-operations.md).
No populated server files, containers or databases were changed in this task.

Reproduce the alias merge from the repository root:

```bash
python3 tools/location-rules/expand_locality_aliases.py IT /path/to/IT.txt \
  docs/research/italy-event-location-rules.json \
  docs/research/italian-locality-alias-provenance.tsv
```

This merges reviewed forms and sourced Latin-script alternatives into the existing
rulebook. It does not discard reviewed shorthand such as ambiguous `Reggio`.
Imported non-Latin names remain available through imported places independently.
The JSON examples include `Un incendio è divampato a Roma`, time-adverb variants,
negated variants, unconfirmed reports and risk-only wording. They remain fixtures
for the owner to run; syntax/compilation checks do not prove semantic completeness.
