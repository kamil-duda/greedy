# Phase 2 notes

Findings of the [Phase 2 skeleton](phase-2.md). The rest of these notes is written when the phase ends (Task 13).

## Legacy tests not ported

The ported tests are `HeuristicChoiceSpec` and `PreparationSpec` (engine, pending until Phase 3), `LegacyFormatsTest` and `LegacyFileNamesTest` (exports, pending until Phase 4), plus the two golden runners, `GoldenRulesSpec` and `GoldenFormatsTest`. These legacy tests are not ported:

- `WebLayerTest`, `StorageIT`, `StorageValidationTest`, `SparkMongoIT` and `EndToEndGoldenIT` pin the legacy HTTP and GridFS behaviour, which Phases 4–5 replace. Their replacements are the security, upload and export tests of Phases 4–5.
- `ExplorationServiceTest`: its file names are ported (`LegacyFileNamesTest`); its fallbacks for unknown or missing form values cannot occur with the typed `Mode` and `Heuristic`.
- The 2017 tests under `legacy/src/test/java/org/kduda/greedy/unit`: those on the heuristics, the rule formats and decision-table preparation run on `paper-sample`, `complex-sample`, `sample`, `inconsistencies` and `empty.csv`, which the golden fixture cases (`golden/inputs/fixtures`) and `edge/header-only` cover, with `PreparationSpec` for the preparation steps. `CsvInputTest` and the `storage` tests pin legacy CSV reading and GridFS, replaced in Phase 4.
- `SparkTestConfigTest`, `LegacyRulesTest`, `LegacyPipelineMatchesServiceTest`, the `golden` package and the `integration` package (`SampleIT`, `MongoSparkIT`) test the legacy test infrastructure or MongoDB access.
