# Locality coverage: deploy and inspect

Rules, imported places and coordinates are separate requirements. Alias expansion
cannot repair an absent Mongo place or invent its latitude/longitude. The approved
policy remains description priority, title fallback, exactly one preferred possible
event city, and valid imported coordinates. Ordinary mentions remain searchable.

## Use the deployed rules

PL and IT rulebooks are packaged with every application build. Their country is
selected by `EAGLE_EYE_NATION_ID`. In the protected `/etc/eagle-eye/pl.env` and
`it.env`, leave `EAGLE_EYE_LOCATION_RULES_FILE=` empty to use bundled rules. Existing
nonempty settings are deliberate overrides and continue to take precedence; the
application will not silently replace them. Apply environment changes through the
normal country deployment/recreation. Preserve credentials and unrelated settings.
The Compose mount's `/opt/eagle-eye/location-rules` directory must still exist.

For an intentional host override, copy the current JSON from the checkout:

```bash
install -m 0644 docs/research/poland-event-location-rules.json /opt/eagle-eye/location-rules/pl.json
install -m 0644 docs/research/italy-event-location-rules.json /opt/eagle-eye/location-rules/it.json
```

Keep the corresponding environment path `/data/location-rules/pl.json` or `it.json`.
The application caches parsed rules and reloads a changed path/mtime/size. Restart
if the replacement preserves these attributes. Invalid/mismatched explicit overrides
do not fall back silently to another country. Coverage diagnostics report errors.

## Inspect imported candidates

Run this only on the server's internal Docker network. Change `pl` to `it` for Italy.
Do not add this administrative route to the public APISIX/Gateway routing.

```bash
docker run --rm --network backbone curlimages/curl:8.12.1 \
  --silent --show-error --fail-with-body --max-time 30 \
  'http://eagle-eye-pl:8080/internal/geonames/coverage'
```

Current bundled counts: PL **1,757**, IT **8,374**. An `override` with a smaller
configured count may be an older/custom file. `missingLocalities` counts configured
IDs absent as a matching-country LOCALITY; `invalidCoordinates` counts imported
candidates with missing, nonfinite or out-of-range coordinates. Each sample has at
most 20 IDs. These are dictionary diagnostics, not the count of news events, and
an incomplete import never means there are no events or risks.

## Repair imports explicitly

Use the reviewed, extracted country snapshots on the host:
`/opt/eagle-eye/geonames/PL.txt` and `IT.txt`. Configure inside-container paths
`EAGLE_EYE_GEONAMES_FILE=/data/geonames/PL.txt` or `IT.txt` in the matching protected
environment file, and redeploy after changing it. Keep each country's places
collection and `EAGLE_EYE_NATION_ID` intact. Then trigger its existing endpoint:

```bash
docker run --rm --network backbone curlimages/curl:8.12.1 \
  --silent --show-error --fail-with-body --max-time 1800 \
  --request POST --write-out '\nHTTP %{http_code}\n' \
  'http://eagle-eye-pl:8080/internal/geonames/import'
```

HTTP 204 means the explicit import finished. Repeat coverage inspection afterward.
The importer upserts supported source records, including source coordinates; it
does not delete news history. It is not a deletion/reconciliation migration for
places absent from a newer snapshot. No automatic startup import or remote data
repair was performed by this repository change.

## Known limits

- GeoNames seats are a bounded snapshot, including historical or duplicate names;
  they are not an exhaustive current municipality register. PPLX quarters and the
  many unselected PPL settlements remain outside automatic marker candidacy.
- Equal or historical aliases can be ambiguous. Missing coordinates on one of two
  candidate cities must not make the other appear certain.
- Rules cover explicit wording patterns, not unrestricted language understanding.
  Adjectives, institutions, warnings, negations and actual event venues differ.
- Candidates are fetched once per response page. The larger Italian set needs
  deployment load observation; no concurrent-load benchmark was run here.
