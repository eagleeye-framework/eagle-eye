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
