# AutoDiag-WiCAN Diagnostic Data

This directory defines the contract for the separate diagnostic data repository.

## Proposed repository

`AutoDiag-WiCAN-Diagnostic-Data`

The data repository should contain only data that we are legally allowed to redistribute, plus metadata derived from proprietary reference material without copying proprietary payloads.

## Initial upload set

Priority order:

1. Public SAE/J1979 OBD Mode 01/02/03/06/09 definitions and tests.
2. Public UDS service/DID definitions and standards-derived mappings.
3. Our own vehicle/ECU/signal schema.
4. Safe ROD metadata index: filename, SHA-256, section tags, platform/family hints and provenance; **not** raw `.rod` files.
5. VCDS AutoScan-derived chassis/address inventory only where redistribution is permitted; otherwise keep the source local and export only our own normalized metadata.
6. Verified vehicle captures/replays produced by AutoDiag-WiCAN.

The application must treat this repository as optional knowledge. Live vehicle evidence always has higher trust than database metadata.

## Automated integrity audit

The `diagnostic-data` collection is audited by `tools/validate_diagnostic_data.py` in CI. The audit checks schema versions, manifest record counts, SHA-256 integrity hashes, globally unique record IDs, source provenance, ECU/vehicle references, verification states and candidate promotion evidence. Unresolved vehicle scope is reported as a warning; the auditor never invents scope, rewrites records or promotes a candidate. Run the regression suite with `python -m unittest discover -s tools/tests -p "test_validate_diagnostic_data.py" -v`.
