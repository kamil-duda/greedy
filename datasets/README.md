# Datasets

Larger public datasets for runs the golden corpus does not cover: legacy was too slow on them, so they have no golden outputs. `AcceptanceSpec` (`make acceptance`) induces rules from them on the local Spark services and compares them with the reference implementation.

| File | Citation | Archive | SHA-256 of archive | Rows |
|---|---|---|---|---|
| `uci/nursery.csv` | Rajkovic, V. (1989). Nursery [Dataset]. UCI Machine Learning Repository. https://doi.org/10.24432/C5P88W | https://archive.ics.uci.edu/static/public/76/nursery.zip | `914780f5e3050895216cb91f9e4a1408f3c0813b5854d5a6d6c601c2882091dd` | 12,960 |

From the [UCI Machine Learning Repository](https://archive.ics.uci.edu), licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/); downloaded 2026-12-12 (archive 42,703 bytes). The CSV is `nursery.data` with a header row, values unchanged, the decision `class` last:

```bash
python3 -I golden/scripts/prepare_public_datasets.py --source-dir <unpacked archive> --out datasets/uci --datasets nursery
```
