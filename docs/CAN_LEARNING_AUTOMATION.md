# CAN Learning & Automation — priority implementation specification

**Status:** P0 / highest feature priority  
**Target profile:** Tesla Model Y Performance, model year 2023 (scope must be confirmed from vehicle identity; no signal mapping is assumed)  
**Primary adapter:** WiCAN PRO  
**Implementation home:** `android/core` for domain/capture/analysis; `android/app` for Android UI, BLE proximity and permissions; `android/simulator` for deterministic fixtures.

## Product goal

Turn passive CAN observations into evidence-backed, reusable vehicle events and then let users compose safe automations from verified events and approved action providers.

Example learning session:

1. Connect WiCAN PRO and start passive capture.
2. Record a quiet baseline.
3. User taps **Mark event** immediately before/after a manual vehicle action (for example, pressing the vehicle's normal unlock control).
4. Continue capture through the event and a settling window.
5. Compare baseline and event windows; show candidate CAN IDs, payload-byte changes, cadence, counters and capture quality.
6. Repeat the same experiment and optionally run a negative/control experiment.
7. Save a candidate event only with raw-capture provenance, vehicle/firmware/transport scope and confidence evidence.
8. Build an automation using that event only after it has a verified semantic meaning and an approved action provider.

The capture is passive. The app must not send frames merely because a candidate was observed.

## P0 delivery sequence

### CL-001 — passive capture session
- Connect through a firmware-verified WiCAN PRO receive path.
- Support explicit start, pause, resume and stop; reconnect without silently joining unrelated sessions.
- Record monotonic timestamps and wall-clock anchor, CAN ID, standard/extended flag, DLC, payload, remote/error flags when available, source transport, bitrate/configuration evidence and capture sequence.
- Track RX rate, bytes, observed IDs, queue depth, dropped/overrun indicators and transport disconnects where measurable.
- Backpressure must be bounded and visible; never silently claim a lossless capture.
- Reuse the existing `autodiag-can-capture-v1` artifact. Version changes require migration/compatibility tests.
- Persist raw capture independently of derived analysis; allow export/import and integrity hash.

### CL-002 — event marker and experiment timeline
- Add user-defined markers with label, timestamp, notes and optional action category.
- Support pre-event baseline, event window and post-event settling window.
- Markers annotate the capture; they do not trigger vehicle actions.
- Allow multiple markers and repeated trials in one experiment.
- Record operator-entered action text; do not infer that the action succeeded.

### CL-003 — differential analysis
- Integrate and complete the existing `CanMiningDiff`, `CanFrameView` and `CanCaptureMiningAdapter` rather than create a second pipeline.
- Compare matched baseline/event windows per CAN ID and DLC.
- Report newly observed IDs, missing IDs, changed payload bytes/bits, value-frequency/cadence changes, burst timing and periodic/event/mixed classification.
- Separate stable payload bits from rolling counters/checksums/time-dependent bytes where evidence permits.
- Handle unsorted input, timestamp ties, sparse traffic, capture gaps, malformed frames, mixed DLC and empty windows deterministically.
- Every finding links to exact source frame ranges and time windows.

### CL-004 — candidate event classification and confidence
- Candidate categories: state-change observation, periodic telemetry, event-correlated traffic, unknown.
- Confidence must be explainable and based on repeatability, baseline separation, timing alignment, sample count, capture quality and negative/control experiments.
- Correlation is not causation. A single trial cannot produce a verified semantic signal.
- Use states `CANDIDATE`, `PARTIALLY_VERIFIED`, `VERIFIED`, `REJECTED`, `BLOCKED`.
- Never invent a CAN ID, bit meaning, unit, ECU owner or command meaning.

### CL-005 — event library and evidence provenance
- Store named events, experiment IDs, raw capture hashes, vehicle/VIN scope (privacy-aware), model/year/region, ECU/software identity if known, WiCAN firmware, transport and capture configuration.
- Preserve raw evidence, derived observations, analysis algorithm version and verification history.
- Export/import versioned JSON plus referenced capture files.
- Shareable profiles must omit VIN, credentials, device secrets and precise location by default.
- Allow users to edit/delete optional notes and location metadata.

### CL-006 — automation builder
- Compose rules from verified semantic events, verified live signals, time/context conditions and local phone context.
- Support dry-run/replay before activation; show exactly which trigger/conditions matched and which action would run.
- Store rules as versioned data, not UI-only state.
- Maintain audit log, cooldowns, debounce, stale-data gate, duplicate-trigger suppression and explicit enable/disable.
- Never activate a rule from an unverified raw CAN ID or payload pattern alone.

### CL-007 — proximity trigger and action providers
- Add Android BLE proximity detection with calibrated/ configurable thresholds, hysteresis, dwell time, lost-signal timeout and background-permission handling.
- RSSI is noisy; proximity must be treated as an estimate, not exact distance. Require a second condition (for example phone key/authentication, vehicle state, or user confirmation) to avoid accidental triggers.
- Prefer official, authenticated Tesla/Fleet API or another verified authorized provider for vehicle unlock actions.
- CAN observations may be used as evidence or state conditions, not as a shortcut around vehicle authentication.
- Any future direct CAN TX remains isolated, default-off, vehicle-scope allowlisted, explicitly confirmed and separately safety-reviewed. Captured frames must never be replayed as a way to unlock, start, move or actuate the vehicle.

## UI flow

1. **CAN Learning** — adapter status, passive/RX-only indicator, capture quality and Start/Stop.
2. **Experiment** — baseline/event/post-event timeline, marker button, notes and repeat-trial counter.
3. **Analysis** — ranked candidate IDs/bytes with before/after visualization, source frame links, timing and confidence explanation.
4. **Event Library** — candidate/verified state, vehicle scope, provenance, export/import.
5. **Automation Builder** — trigger, conditions, action provider, dry-run, audit history and activation gate.

All user-facing strings should be Czech-first and include concise explanations for confidence and verification states.

## Safety and privacy invariants

- Passive sniffing does not transmit CAN frames or issue diagnostic requests unless the user separately starts a clearly identified active diagnostic session.
- Do not replay captured frames to a live vehicle.
- Do not reverse or bypass immobilizer, key pairing, security gateway or authentication mechanisms.
- Do not infer a valid command from a frame correlated with a button press.
- Do not unlock a vehicle from raw CAN correlation. Use an authenticated, authorized provider with explicit user opt-in and fail-closed behavior.
- Never run proximity unlock while driving; require vehicle parked/secure-state evidence where available.
- No automation may silently upgrade an unverified candidate to a command.
- Credentials and tokens must use Android secure storage and must never be included in captures, logs, exports or evidence bundles.
- Driving capture must not require the driver to interact with the phone; provide passenger/parked operation guidance.

## Acceptance criteria

- A simulator fixture can replay a baseline + marked event experiment deterministically.
- The analyzer identifies injected changed IDs/bytes without flagging unrelated periodic traffic as a semantic event.
- Repeatability and negative-control tests affect confidence as expected.
- Capture gaps and queue overflow are visible and lower/limit confidence.
- Export/import preserves raw frames, markers, metadata and hashes.
- Dry-run automation never sends vehicle commands.
- Unverified candidates cannot be selected as executable triggers.
- No real-vehicle command or CAN TX is exercised by unit/integration tests.
- Unit tests, simulator/replay tests, Android build/lint and relevant CI all pass on the exact commit before merge.

## Implementation notes

- Inspect the existing CAN mining branch and current implementation before changing APIs.
- Keep the capture model backward-compatible with `autodiag-can-capture-v1`.
- Prefer a cohesive implementation slice: domain model + deterministic analyzer integration + tests + documentation, rather than many tiny commits.
- Keep the active WiCAN firmware/API version explicit. Do not assume BLE/raw-frame streaming exists in every firmware version; verify the exact supported endpoint/transport first.
- Hardware validation is a later gate. Until a physical WiCAN PRO capture is performed, label the live transport integration as unverified.
