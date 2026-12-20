# Registry place lookup

`GET /api/places?nationId=pl&keyword=Bytom&type=LOCALITY&region=Śląskie`
resolves imported geographic names independently of news or event evidence.
`nationId` must match this instance; `keyword` and optional `region` are nonblank
and at most 200 characters. `type` is a PlaceType, default LOCALITY. `region` is
only allowed for localities and must resolve uniquely to an imported REGION.

The result is `{ "matches": [...], "hasMore": false }`. Each match contains
`id`, `name`, lowercase `countryCode`, `type`, nullable `latitude`/`longitude`,
and `context` (immediate supported parent names towards the country, excluding
the country). Context follows imported parent links, because localities do not
store administrative keys. Missing links do not authorize a regional match.

Names and aliases use the existing NFC, quoted whole-name and Polish spelling
matching. Configured locality keywords/inflections are also considered. Results
are country/type scoped, ID-deduplicated and limited to 20 plus `hasMore`.
Mongo cursors close after the bounded result; repeated names remain ambiguous.
Invalid coordinates become null, but the candidate remains in the result.

The caller may automatically center a map only for one result with coordinates
and `hasMore=false`. Otherwise request an explicit choice/refinement, report no
match, or show unavailable coordinates. Parent cycles/depth are bounded. This
endpoint does not infer a report location, select an event, or alter history.

Examples: `Roma` and `Rome` resolve through imported Italian aliases; `Bytom`
works without a curated frontend entry; configured `Bytomiu` also resolves.
The scope is every supported imported place and recorded alias, not arbitrary
unrecorded spellings or places missing from the GeoNames import.
