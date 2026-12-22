# Datasets

Larger public datasets for runs the golden corpus does not cover: legacy was too slow on them, so they have no golden outputs. `make acceptance` uses them on the local stack: `AcceptanceSpec` compares the engine's rules with the reference implementation's, `StackAcceptanceTest` the rules of a run through PostgreSQL with the engine's.

| File | Citation | Archive | SHA-256 of archive | Rows |
|---|---|---|---|---|
| `uci/nursery.csv` | Rajkovic, V. (1989). Nursery [Dataset]. UCI Machine Learning Repository. https://doi.org/10.24432/C5P88W | https://archive.ics.uci.edu/static/public/76/nursery.zip | `914780f5e3050895216cb91f9e4a1408f3c0813b5854d5a6d6c601c2882091dd` | 12,960 |
| `uci/mushroom.csv` | Mushroom [Dataset]. (1981). UCI Machine Learning Repository. https://doi.org/10.24432/C5959T | https://archive.ics.uci.edu/static/public/73/mushroom.zip | `face32f32647e0d939f6233f36dd30dd5d619ae9f3f9b8e10bea4ac7e1f60b1a` | 8,124 |

From the [UCI Machine Learning Repository](https://archive.ics.uci.edu), licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/); nursery downloaded 2026-12-12 (archive 42,703 bytes), mushroom 2026-12-22 (141,318 bytes). `nursery.csv` is `nursery.data` with a header row, the decision `class` last. `mushroom.csv` is `agaricus-lepiota.data` with a header row (names from `agaricus-lepiota.names`) and `class` moved from first to last. Values are unchanged; mushroom's 2,480 missing `stalk-root` values stay `?`, an ordinary value until registry #9:

```bash
python3 -I golden/scripts/prepare_public_datasets.py --source-dir <unpacked archive> --out datasets/uci --datasets nursery,mushroom
```
