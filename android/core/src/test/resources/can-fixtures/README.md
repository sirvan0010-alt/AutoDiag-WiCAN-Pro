# CAN golden fixtures

Fixture corpus revision: **v1**  
Scope: synthetic classic-CAN/SLCAN parser, capture compatibility and offline mining regression data.

## Files

- `slcan-golden-v1.tsv`: explicit valid and invalid SLCAN examples. Fields are name, encoded line, expected kind, identifier (hex), DLC and payload (hex).
- `capture-v1-legacy-remote.json`: historical capture-v1 sample with a remote frame and no `remoteDlc` field. The old format cannot recover the requested DLC; decoding must use 0.
- `can-mining-golden-v1.tsv`: synthetic baseline/event/post records used to check event-only identifiers, changed payload bytes, negative controls and post-window exclusion.

## Safety and provenance

All records are synthetic test vectors, not vehicle captures. They are checked into the test resources only and must never be routed to a live CAN transport. A candidate from `CanMiningDiff` is an observation for review, not a decoded signal, proof of causation or an executable command. This fixture corpus contains no CAN transmit instructions.

When changing fixture semantics, increment the corpus revision and update the matching expected assertions in the same change.

- Additional v1 scenarios cover a rolling-counter byte beside an unknown checksum-like byte, sparse traffic with repeated long gaps, and repeatability of identical experiments. Counter classification is explicitly heuristic; unknown checksum bytes remain unclassified rather than being discarded.
- SLCAN stream regression coverage sends an oversized line across multiple chunks, verifies one overflow diagnostic, and verifies that the next valid frame is decoded normally.
- Corrected the extended-data v1 sample to `T18DAF11020102`: after the 8-digit identifier, the DLC is exactly one hex digit (`2`), followed by two data bytes (`01 02`). The previous sample had an extra `A` before the payload and was correctly rejected by the strict decoder.
