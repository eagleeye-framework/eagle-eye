#!/usr/bin/env python3
"""Refresh the Polish rules' city forms from GeoNames, GUS SIMC, and SGJP."""

import argparse
import csv
import gzip
import json
import re
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
from unicodedata import normalize


PROVINCES = dict(enumerate((
    "DOLNOŚLĄSKIE", "KUJAWSKO-POMORSKIE", "ŁÓDZKIE", "LUBELSKIE", "LUBUSKIE",
    "MAŁOPOLSKIE", "MAZOWIECKIE", "OPOLSKIE", "PODKARPACKIE", "PODLASKIE",
    "POMORSKIE", "ŚLĄSKIE", "ŚWIĘTOKRZYSKIE", "WARMIŃSKO-MAZURSKIE",
    "WIELKOPOLSKIE", "ZACHODNIOPOMORSKIE",
), start=72))

# The city and another populated locality share the name in the same province.
REVIEWED_IDS = {("Sosnowiec", "ŚLĄSKIE"): "3085128"}

# Standard compound forms checked against Polish Wiktionary, plus the requested short form Bielsku.
COMPOUND_FORMS = {
    "Bielsko-Biała": ("Bielska-Białej", "Bielsku-Białej", "Bielsko-Białą", "Bielskiem-Białą", "Bielsku"),
    "Jastrzębie-Zdrój": ("Jastrzębia-Zdroju", "Jastrzębiu-Zdrojowi", "Jastrzębiem-Zdrojem", "Jastrzębiu-Zdroju"),
    "Ruda Śląska": ("Rudy Śląskiej", "Rudzie Śląskiej", "Rudę Śląską", "Rudą Śląską", "Rudo Śląska"),
    "Dąbrowa Górnicza": ("Dąbrowy Górniczej", "Dąbrowie Górniczej", "Dąbrowę Górniczą", "Dąbrową Górniczą", "Dąbrowo Górnicza"),
    "Siemianowice Śląskie": ("Siemianowic Śląskich", "Siemianowicom Śląskim", "Siemianowicami Śląskimi", "Siemianowicach Śląskich"),
    "Tarnowskie Góry": ("Tarnowskich Gór", "Tarnowskim Górom", "Tarnowskimi Górami", "Tarnowskich Górach"),
    "Zielona Góra": ("Zielonej Góry", "Zielonej Górze", "Zieloną Górę", "Zieloną Górą", "Zielona Góro"),
}

KEYWORDS = {"Bielsko-Biała": ["Bielsko-Biała", "Bielsko"]}


@dataclass
class Locality:
    geo_id: str
    names: set[str]


def name_key(text):
    return normalize("NFC", text).casefold()


def folded_key(text):
    decomposed = normalize("NFD", name_key(text).replace("ł", "l"))
    plain = "".join(char for char in decomposed if not "\u0300" <= char <= "\u036f")
    return re.sub(r"[\s\-‐‑]+", " ", plain)


def read_geonames(path):
    primary_names = defaultdict(list)
    alternate_names = defaultdict(list)
    with path.open(encoding="utf-8") as source:
        for row in source:
            fields = row.rstrip("\r\n").split("\t")
            if len(fields) < 11 or fields[6] != "P" or fields[8] != "PL":
                continue
            if fields[7] not in {"PPL", "PPLC"} and not fields[7].startswith("PPLA"):
                continue
            geo_id, name, ascii_name, aliases = fields[:4]
            province = PROVINCES.get(int(fields[10])) if fields[10].isdigit() else None
            names = {name_key(value) for value in [name, ascii_name, *aliases.split(",")] if value}
            place = Locality(geo_id, names)
            primary_names[folded_key(name), province].append(place)
            for alias in names:
                alternate_names[alias, province].append(place)
    return primary_names, alternate_names


def match_cities(path, primary_names, alternate_names):
    with path.open(encoding="utf-8-sig", newline="") as source:
        for row in csv.DictReader(source):
            if row["typeCode"] != "96":
                continue
            name, province = row["name"], row["province"]
            candidates = [place for place in primary_names.get((folded_key(name), province), [])
                          if name_key(name) in place.names]
            if not candidates:
                candidates = alternate_names.get((name_key(name), province), [])
            if reviewed_id := REVIEWED_IDS.get((name, province)):
                candidates = [place for place in candidates if place.geo_id == reviewed_id]
            if len(candidates) == 1:
                yield name, candidates[0]


def read_inflections(path, names):
    forms = defaultdict(set)
    base_numbers = defaultdict(set)
    with gzip.open(path, "rt", encoding="utf-8") as source:
        for row in source:
            fields = row.rstrip("\n").split("\t")
            if len(fields) < 4 or (len(fields) > 4 and fields[4]):
                continue
            form, lemma, tag, category = fields[:4]
            name = lemma.split(":", 1)[0]
            if name not in names or "nazwa_geograficzna" not in category.split("|"):
                continue
            parts = tag.split(":")
            if len(parts) < 4 or parts[0] != "subst":
                continue
            for number in parts[1].split("."):
                forms[name, lemma, number].add(form)
                if form == name and "nom" in parts[2].split("."):
                    base_numbers[name, lemma].add(number)
    results = defaultdict(set)
    for (name, lemma), numbers in base_numbers.items():
        # Use singular forms for singular names, and plural for names such as Katowice.
        if "sg" in numbers or "pl" in numbers:
            number = "sg" if "sg" in numbers else "pl"
            results[name].update(forms[name, lemma, number])
    return results


def update_rules(path, aliases):
    rules = json.loads(path.read_text(encoding="utf-8"))
    rules["localityAliases"] = {}
    rows = [f"    {json.dumps(geo_id)}: {json.dumps(entry, ensure_ascii=False)}"
            for geo_id, entry in sorted(aliases.items())]
    alias_block = "  \"localityAliases\": {\n" + ",\n".join(rows) + "\n  }"
    result = json.dumps(rules, ensure_ascii=False, indent=2).replace('  "localityAliases": {}', alias_block, 1)
    path.write_text(result + "\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for arg in ("geonames", "simc_export", "sgjp", "rules"):
        parser.add_argument(arg, type=Path)
    args = parser.parse_args()
    cities = list(match_cities(args.simc_export, *read_geonames(args.geonames)))
    inflections = read_inflections(args.sgjp, {name for name, _ in cities})
    aliases = {}
    for name, place in cities:
        forms = inflections[name].union(COMPOUND_FORMS.get(name, ()))
        missing = sorted({form for form in forms if name_key(form) not in place.names}, key=name_key)
        entry = {"mentions": missing}
        if name in KEYWORDS:
            entry["keywords"] = KEYWORDS[name]
        # IDs also define marker candidates, even when GeoNames already has every form.
        aliases[place.geo_id] = entry
    update_rules(args.rules, aliases)
    print(f"Matched {len(cities)} cities and added {sum(len(entry['mentions']) for entry in aliases.values())} "
          f"forms across {len(aliases)} locality records.")


if __name__ == "__main__":
    main()
