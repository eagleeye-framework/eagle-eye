# Italian location rules and aliases

The owner requested Italian parsing and aliases after approving the conservative
live-marker policy. `italy-event-location-rules.json` uses the existing LocationRules
schema and FeedService matcher; no new recognition engine is introduced.

## Coverage and provenance

The file contains 15 ordered rules and 1,294 configured name forms for 159 imported
Italian locality IDs across all 20 GeoNames first-level administrative groups.
Names/IDs were sourced from the free [GeoNames Italy dump](https://download.geonames.org/export/dump/IT.zip)
on 20 December 2026. GeoNames data is CC BY 4.0 and supplied without an accuracy guarantee:
https://download.geonames.org/export/dump/readme.txt.

Country-file SHA-256: `8ea39ab5150a9984216f8c8dbb35363945dbc7e466ec011a91eecd1f407428d2`.

Select country IT regional/provincial seats (PPLC/PPLA/PPLA2), large municipal seats
(PPLA3 with population at least 50,000), plus the sourced Sanremo municipal seat.
Populated-place districts (PPLX) and other non-administrative populated places (PPL)
were excluded from this initial city-center set, including Rome/Naples/Turin quarters.
This is deliberately incomplete city coverage, not all Italian municipalities.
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

## Deployment

1. Place the extracted GeoNames Italy file at `/opt/eagle-eye/geonames/IT.txt` on
   the Docker host. Preserve the existing `PL.txt` and Mongo volumes.
2. From the Eagle Eye checkout on the host, copy the reviewed rules:

   ```bash
   install -m 0644 docs/research/italy-event-location-rules.json /opt/eagle-eye/location-rules/it.json
   ```

3. Set these in the existing protected `/etc/eagle-eye/it.env`, preserving Mongo
   credentials, country topics, collections and every unrelated setting:

   ```dotenv
   EAGLE_EYE_NATION_ID=it
   EAGLE_EYE_GEONAMES_FILE=/data/geonames/IT.txt
   EAGLE_EYE_LOCATION_RULES_FILE=/data/location-rules/it.json
   ```

4. Deploy the Italy application through its normal verified-artifact workflow so
   it reads the updated environment. The Compose bind now exposes the existing
   `/opt/eagle-eye/geonames` directory at `/data/geonames` read-only. This preserves
   Poland's configured file path and also makes IT.txt available; it creates no
   host files and performs no import at startup. The directory already exists
   wherever the previous PL.txt bind was valid. Countries share these public files,
   not a security-isolated dictionary mount.
5. Trigger the configured Italy import from the host's internal Docker network:

   ```bash
   docker run --rm --network backbone curlimages/curl:8.12.1 \
     --silent --show-error --fail-with-body --max-time 1800 \
     --request POST --write-out '\nHTTP %{http_code}\n' \
     'http://eagle-eye-it:8080/internal/geonames/import'
   ```

   HTTP 204 means completion. Keep this administrative route internal. The source
   registry is configured separately in the Italy collector. No populated server
   file or running container was changed by this repository update.

Both public rule files are now included in the Docker build's test context; the
runtime still uses the configured host-mounted rule file. No database migration,
news-history rewrite or collection/publisher-geography inference is performed.
