# Polish locality aliases

`localityAliases` in `poland-event-location-rules.json` adds Polish city forms by
GeoNames ID. Feed matching uses these forms alongside the imported names and
aliases. A form supplies the name to the location rules, which still evaluate how
the text uses it. Query shorthand is listed separately under `keywords`.

The comparison uses three inputs.

- The GeoNames `PL.txt` used for the places import. The generated forms exclude
  spellings already in that record's name, ASCII name, or aliases.
- The [GUS SIMC and TERC export, 2026-01-01](https://otodane.pl/en/polish-localities)
  ([CSV](https://otodane.pl/data/polish-localities.csv)). Type `96` identifies cities
  and towns. The generator matches their names and provinces to GeoNames.
- The [SGJP export](https://download.sgjp.pl/morfeusz/current/) `sgjp-20261213.tab.gz`,
  dictionary ID `pl.sgjp.sgjp-2026.12.14`. The generator retains standard forms of
  geographic nouns in the same grammatical number as the city name.
  See the [SGJP license](sgjp-license.txt).

Polish Wiktionary provides additional compound forms for
[Bielsko-Biała](https://pl.wiktionary.org/wiki/Bielsko-Bia%C5%82a),
[Jastrzębie-Zdrój](https://pl.wiktionary.org/wiki/Jastrz%C4%99bie-Zdr%C3%B3j),
[Ruda Śląska](https://pl.wiktionary.org/wiki/Ruda_%C5%9Al%C4%85ska),
[Dąbrowa Górnicza](https://pl.wiktionary.org/wiki/D%C4%85browa_G%C3%B3rnicza),
[Siemianowice Śląskie](https://pl.wiktionary.org/wiki/Siemianowice_%C5%9Al%C4%85skie),
[Tarnowskie Góry](https://pl.wiktionary.org/wiki/Tarnowskie_G%C3%B3ry), and
[Zielona Góra](https://pl.wiktionary.org/wiki/Zielona_G%C3%B3ra). The Bielsko-Biała
entry also contains the short forms requested for this project. The reviewed
[Sosnowiec city ID](https://www.geonames.org/3085128/sosnowiec.html) distinguishes
the city from other places with that name.

Coverage depends on the source dictionaries and on matching a city to a single
GeoNames record. The generated set focuses on geographic names and their
inflections. Local adjectives and demonyms can refer to people or organizations
and require separate rules before they can serve as location evidence.

Run this command from the repository root with the downloaded files.

```bash
python3 tools/location-rules/update_polish_aliases.py \
  /path/to/PL.txt /path/to/polish-localities.csv /path/to/sgjp-20261213.tab.gz \
  docs/research/poland-event-location-rules.json
```

The command replaces `localityAliases`. Add reviewed exceptions to the generator
so they remain available on refresh. Deploy the updated JSON to the Polish
instance's mounted rules path with an application version that supports
`localityAliases`.

## Municipal-seat expansion — 24 December 2026

The current rulebook retains 1,757 IDs and 6,642 supplemental forms. In addition to
the previously reviewed GUS town matches, it includes every PPLC/PPLA/PPLA2/PPLA3
record in the owner's PL.txt snapshot. Some municipal seats are villages; this is
not a claim to cover every settlement or every current municipality. The generator
now keeps IDs even when `mentions` is empty: imported aliases still support them,
and those IDs are also needed for marker candidacy. No adjective/demonym generation
or guessed Polish suffixes were introduced.

The supplemental merge uses SGJP geographic-noun forms for source names and aliases,
in the same grammatical number as their nominative. Reviewed compound forms and
Bielsko shorthand are preserved. Unmatched/ambiguous GUS records are not guessed.
The GUS mirror returned 403 during this refresh, so existing reviewed town matches
were retained rather than claiming a fresh GUS reconciliation.

```bash
python3 tools/location-rules/expand_locality_aliases.py PL /path/to/PL.txt \
  docs/research/poland-event-location-rules.json \
  docs/research/polish-locality-alias-provenance.tsv \
  --sgjp /path/to/sgjp-20261213.tab.gz
```

Run the municipal-seat merge after any GUS-based refresh above. Both commands keep
the rule patterns separate from dictionary generation. The merge retains reviewed
existing forms; dictionary removals need a separate review, not silent deletion.

Input SHA-256 values:

- PL.txt: `e135cb145fda62f864e8dd284d2ac0a4ce924d4ef3b00f2f82aabb28b04520ae`.
- SGJP gzip: `756a395fe4ad771ad76eb2de8066010af304da15e3c85aa67003090c80af15f9`.

The [provenance table](polish-locality-alias-provenance.tsv) records each GeoNames
ID, name, feature code, admin1, population and supplemental-form count. Coordinates
come only from imported records. See [the deployment guide](locality-coverage-operations.md).
