#!/usr/bin/env python3
"""Merge sourced GeoNames municipal seats into an existing reviewed country rulebook.

Polish inflections come from SGJP geographic nouns; no suffixes are guessed.
The input GeoNames country file must be the same snapshot used for the places import.
"""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import unicodedata
from update_polish_aliases import COMPOUND_FORMS, KEYWORDS, name_key, read_inflections, update_rules

SEATS = {"PPLC", "PPLA", "PPLA2", "PPLA3"}


def latin_name(value):
    return all(not ch.isalpha() or "LATIN" in unicodedata.name(ch, "") for ch in value) and all(
        ch.isalpha() or ch in " '-’‘.‐‑" or unicodedata.category(ch).startswith("M") for ch in value)


def expand(country, geonames, rules_path, provenance, sgjp=None):
    rules = json.loads(rules_path.read_text(encoding="utf-8"))
    if rules["countryCode"].upper() != country:
        raise ValueError("Rulebook and country do not match")
    aliases = rules["localityAliases"]
    places = {}
    with geonames.open(encoding="utf-8") as source:
        for line in source:
            row = line.rstrip("\r\n").split("\t")
            if len(row) < 19 or row[6] != "P" or row[8] != country:
                continue
            if row[7] not in SEATS and row[0] not in aliases:
                continue
            places[row[0]] = row
    missing = set(aliases) - places.keys()
    if missing:
        raise ValueError(f"Snapshot lacks {len(missing)} previously reviewed IDs; review before refreshing")
    names = {name for row in places.values() for name in [row[1], row[2], *row[3].split(",")] if name}
    inflections = read_inflections(sgjp, names) if country == "PL" else {}
    rows = []
    for geo_id, row in sorted(places.items()):
        entry = aliases.setdefault(geo_id, {"mentions": []})
        forms = list(entry.get("mentions", []))
        imported = [row[1], row[2], *row[3].split(",")]
        if country == "IT":
            forms.extend(value for value in imported if value and latin_name(value)
                         and (value in row[1:3] or sum(ch.isalpha() for ch in value) >= 4))
            forms.extend(value.replace("'", "’") for value in list(forms) if "'" in value)
        else:
            for name in imported:
                forms.extend(inflections.get(name, ()))
                forms.extend(COMPOUND_FORMS.get(name, ()))
                if name in KEYWORDS:
                    entry["keywords"] = KEYWORDS[name]
        dedup = {name_key(value): unicodedata.normalize("NFC", value) for value in sorted(forms)}
        if country == "PL":
            existing = {name_key(value) for value in imported}
            dedup = {key: value for key, value in dedup.items() if key not in existing}
        entry["mentions"] = sorted(dedup.values(), key=name_key)
        rows.append([geo_id, row[1], row[7], row[10], row[14], len(entry["mentions"])])
    update_rules(rules_path, aliases)
    with provenance.open("w", encoding="utf-8", newline="") as output:
        writer = csv.writer(output, delimiter="\t", lineterminator="\n")
        writer.writerow(["geonames_id", "name", "feature_code", "admin1", "population", "configured_forms"])
        writer.writerows(rows)
    print(f"{country}: {len(places)} locality IDs; {sum(len(e['mentions']) for e in aliases.values())} forms")
    print(f"GeoNames SHA-256: {hashlib.sha256(geonames.read_bytes()).hexdigest()}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("country", choices=["PL", "IT"])
    parser.add_argument("geonames", type=Path)
    parser.add_argument("rules", type=Path)
    parser.add_argument("provenance", type=Path)
    parser.add_argument("--sgjp", type=Path)
    args = parser.parse_args()
    if args.country == "PL" and args.sgjp is None:
        parser.error("--sgjp is required for Polish inflections")
    expand(args.country, args.geonames, args.rules, args.provenance, args.sgjp)


if __name__ == "__main__":
    main()
