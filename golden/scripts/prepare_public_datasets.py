#!/usr/bin/env python3
"""Convert raw UCI dataset files into golden-corpus CSVs: a header row, values unchanged, decision attribute last.

Usage:
    python3 -I golden/scripts/prepare_public_datasets.py --source-dir DIR --out golden/inputs/public
    python3 -I golden/scripts/prepare_public_datasets.py --source-dir DIR --out datasets/uci --datasets nursery,mushroom

DIR holds the unpacked UCI archives (any subdirectories): lenses.data, zoo.data, car.data, monks-1.train,
monks-2.train, monks-3.train for the corpus sets (the default), nursery.data for nursery, agaricus-lepiota.data for
mushroom. Sources and checksums are listed in golden/README.md and datasets/README.md.
"""
import argparse
import csv
import pathlib
import sys


def find(source_dir, name):
    matches = sorted(source_dir.rglob(name))
    if not matches:
        sys.exit(f"missing {name} under {source_dir}")
    return matches[0]


def data_lines(path):
    return [line for line in path.read_text(encoding="ascii").splitlines() if line.strip()]


def write(out_dir, name, header, rows):
    path = out_dir / f"{name}.csv"
    with path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f, lineterminator="\n")
        writer.writerow(header)
        writer.writerows(rows)
    print(f"{path}: {len(rows)} rows")


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--source-dir", required=True, type=pathlib.Path)
    parser.add_argument("--out", required=True, type=pathlib.Path)
    parser.add_argument("--datasets", default="lenses,zoo,car,monks",
                        help="comma-separated: lenses, zoo, car, monks (the corpus sets, default), nursery, mushroom")
    args = parser.parse_args()
    chosen = args.datasets.split(",")
    unknown = set(chosen) - {"lenses", "zoo", "car", "monks", "nursery", "mushroom"}
    if unknown:
        sys.exit(f"unknown datasets: {', '.join(sorted(unknown))}")
    args.out.mkdir(parents=True, exist_ok=True)

    # lenses.data: whitespace-separated "id age prescription astigmatic tear-rate class"; drop id
    if "lenses" in chosen:
        write(args.out, "lenses",
              ["age", "spectacle-prescription", "astigmatic", "tear-production-rate", "contact-lenses"],
              [line.split()[1:] for line in data_lines(find(args.source_dir, "lenses.data"))])

    # zoo.data: "animal_name,<16 attributes>,type"; drop animal_name
    if "zoo" in chosen:
        write(args.out, "zoo",
              ["hair", "feathers", "eggs", "milk", "airborne", "aquatic", "predator", "toothed", "backbone",
               "breathes", "venomous", "fins", "legs", "tail", "domestic", "catsize", "type"],
              [line.split(",")[1:] for line in data_lines(find(args.source_dir, "zoo.data"))])

    # car.data: already "<6 attributes>,class"
    if "car" in chosen:
        write(args.out, "car",
              ["buying", "maint", "doors", "persons", "lug_boot", "safety", "class"],
              [line.split(",") for line in data_lines(find(args.source_dir, "car.data"))])

    # monks-N.train: space-separated "class a1 a2 a3 a4 a5 a6 id"; drop id, move class last
    if "monks" in chosen:
        for n in (1, 2, 3):
            rows = []
            for line in data_lines(find(args.source_dir, f"monks-{n}.train")):
                parts = line.split()
                rows.append(parts[1:7] + [parts[0]])
            write(args.out, f"monks-{n}", ["a1", "a2", "a3", "a4", "a5", "a6", "class"], rows)

    # nursery.data: already "<8 attributes>,class"
    if "nursery" in chosen:
        write(args.out, "nursery",
              ["parents", "has_nurs", "form", "children", "housing", "finance", "social", "health", "class"],
              [line.split(",") for line in data_lines(find(args.source_dir, "nursery.data"))])

    # agaricus-lepiota.data: "class,<22 attributes>"; move class last. A missing stalk-root stays "?"
    if "mushroom" in chosen:
        write(args.out, "mushroom",
              ["cap-shape", "cap-surface", "cap-color", "bruises?", "odor", "gill-attachment", "gill-spacing",
               "gill-size", "gill-color", "stalk-shape", "stalk-root", "stalk-surface-above-ring",
               "stalk-surface-below-ring", "stalk-color-above-ring", "stalk-color-below-ring", "veil-type",
               "veil-color", "ring-number", "ring-type", "spore-print-color", "population", "habitat", "class"],
              [row[1:] + row[:1]
               for row in (line.split(",") for line in data_lines(find(args.source_dir, "agaricus-lepiota.data")))])


if __name__ == "__main__":
    main()
