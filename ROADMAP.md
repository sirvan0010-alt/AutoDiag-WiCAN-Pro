# SEOBD Roadmap

> Master specification: `docs/TODAY_MASTER_PLAN_2026-09-02.md`
> CAN Learning & Automation: `docs/CAN_LEARNING_AUTOMATION.md` (**P0 / highest feature priority**)
> Deep extraction evidence: `diagnostic-data/extraction/SEOBD_DEEP_EXTRACTION_01_12.md`
> Repair/estimate architecture: `docs/REPAIR_KNOWLEDGE_ESTIMATE_ARCHITECTURE.md`
> Oscilloscope architecture: `docs/OSCILLOSCOPE_ARCHITECTURE.md`
> DTC memory architecture: `docs/DTC_MEMORY_AND_CLEAR_ARCHITECTURE.md`
> UI tokens: `docs/UI_TESLA_THEME.md`

## Priority override — CAN Learning & Automation (P0 / start next)

This is the highest-priority feature stream. Implement on top of the existing CAN capture/mining foundation; do not create a parallel capture format or duplicate analyzer.

- [ ] CL-001 passive WiCAN PRO capture session, bounded buffering and capture-quality telemetry
- [ ] CL-002 timestamped event markers, baseline/event/post-event windows and repeated trials
- [ ] CL-003 integrate and complete `CanMiningDiff` / `CanCaptureMiningAdapter` with deterministic tests
- [ ] CL-004 repeatability-aware event classification and explainable confidence
- [ ] CL-005 provenance-backed event library, capture hash, versioned export/import
- [ ] CL-006 rule builder with replay/dry-run, audit, cooldown, debounce and stale-data gates
- [ ] CL-007 Android BLE proximity trigger with hysteresis/dwell and authenticated action-provider boundary
- [ ] CL-008 Tesla unlock automation only through a verified authenticated/authorized provider; no raw-CAN replay
- [ ] Physical WiCAN PRO validation and firmware/transport compatibility record

**Definition of done:** unit + simulator/replay tests, Android build/lint, exact-SHA CI success, evidence/provenance, Czech-first UI and safety review. No vehicle command may be triggered from an unverified CAN candidate.

## Research priority — deep evidence first
- [x] Acquire and hash reference XAPK/native library
- [x] ELF/symbol/source-path inventory
- [x] DWARF semantic field reconstruction
- [x] Vehicle-data request/response chain anchors
- [x] Candidate EV semantic-field registry
- [ ] Protobuf field-number and serialization reconstruction
- [ ] Transport characteristic / framing reconstruction
- [ ] Request → response → field → decoder end-to-end proof
- [ ] Runtime capture corroboration
- [ ] Promote only independently corroborated signals to VERIFIED

## Phase 0 — Foundation
- [x] Vehicle-scope model
- [x] ECU capability model
- [x] Typed diagnostic evidence model
- [x] Diagnostic event stream foundation
- [x] Safety policy / capability-state vocabulary
- [ ] Android skeleton hardening
- [ ] CI build/test baseline

## Phase 1 — WiCAN connectivity
- [ ] TCP/ELM327 transport hardening
- [x] SLCAN/raw-CAN transport hardening
- [ ] Automatic protocol detection
- [x] Transport health metrics
- [x] RX/TX counters and latency foundation
- [x] Adaptive polling foundation
- [ ] Wi-Fi/BLE transport where verified

## Phase 2 — CAN foundation
- [x] CAN frame model
- [x] CAN ID/mask/extended filters
- [x] CAN bus statistics
- [x] Raw CAN monitor UI
- [x] Capture/export
- [x] Replay/simulator
- [ ] Bus-load/error/drop visualization
- [x] SLCAN frame codec with TCP chunk reassembly

## Phase 2A — CAN Learning & Automation (P0; highest priority)
See `docs/CAN_LEARNING_AUTOMATION.md`. This phase takes precedence over starting unrelated feature streams.
- [ ] CL-001 passive capture lifecycle and capture-quality accounting
- [ ] CL-002 event markers and experiment windows
- [ ] CL-003 baseline/event differential analysis
- [ ] CL-004 repeatable event candidate classification and confidence
- [ ] CL-005 evidence-backed event library and portable profiles
- [ ] CL-006 rule builder and deterministic dry-run/replay
- [ ] CL-007 BLE proximity trigger
- [ ] CL-008 authenticated action-provider integration (Tesla unlock)
- [ ] Physical WiCAN PRO verification

## Phase 3 — ISO-TP / UDS / OBD
- [x] ISO-TP frame classification
- [x] ISO-TP receive reassembly
- [x] UDS positive/negative response parsing
- [x] UDS risk classification
- [x] UDS capability gate foundation
- [x] Registry-driven Mode 01 PID decoder
- [x] OBD stored/pending/permanent DTC decoder foundation
- [x] OBD clear-request model
- [x] UDS 0x19/0x14 foundations
- [x] Local DTC history lifecycle model
- [x] ELM ISO-TP AT command builders
- [ ] ISO-TP transmit / flow-control executor
- [ ] Generic OBD-II PID/sensor coverage
- [ ] DTC/freeze-frame/readiness UI
- [ ] DTC clear executor + post-clear verification
- [ ] Evidence persistence integration
- [ ] Mode 06 TID/CID/scaling/unit model

## Phase 4 — ECU discovery and vehicle identification
- [ ] Functional ECU scan
- [ ] Physical ECU discovery
- [ ] ECU identification
- [ ] Software/hardware/calibration identification
- [ ] Exact vehicle/ECU capability cache
- [ ] Make/model/year identification
- [ ] Market identification with explicit source
- [ ] Vehicle profile resolver

## Phase 5 — Live Data / Dashboard / HUD
- [x] Evidence-aware live-data model
- [x] 1–16 selectable live-values UI shell
- [x] Rolling-history buffer model
- [x] Time-series/sparkline rendering shell
- [x] Communication-quality presentation shell
- [x] Profile-driven dashboard model
- [x] Mirrored HUD profile model
- [ ] Connect UI directly to live transport samples
- [ ] Verified generic OBD live-data coverage
- [ ] Landscape production layout
- [ ] Material3 production theme pass

## Phase 6 — Vehicle-specific READ diagnostics
- [ ] Exact vehicle/profile matching
- [ ] Verified signal database — **blocked on deep reconstruction**
- [x] Semantic EV field inventory from native evidence
- [ ] Wire-level decoder reconstruction
- [ ] Model-specific identification where possible
- [ ] Battery telemetry
- [ ] Per-module/per-cell telemetry where exposed
- [ ] Charging telemetry and AC/DC analysis
- [ ] Thermal telemetry
- [ ] Drive-unit telemetry
- [ ] HV isolation/Riso where exposed
- [ ] DTC/status information
- [ ] Public service-source metadata

## Phase 7 — Automated EV health test
- [x] Evidence-first battery-health assessment foundation
- [ ] Data-quality checks
- [ ] STATIC test
- [ ] LOAD test
- [ ] RECOVERY test
- [ ] TREND test
- [ ] CONFIDENCE scoring
- [ ] Battery health report

## Phase 8 — Repair intelligence / estimates
- [ ] `needs_review` handling
- [ ] `RepairSource` / `Procedure` / `Part` models
- [ ] LaborEstimate / PriceEstimate
- [ ] RepairEstimateEngine
- [ ] Exact vehicle/ECU matching
- [ ] DTC → causes → checks → references
- [ ] Parts/labor provenance
- [ ] DIY / service UI modes

## Phase 9 — Pre-purchase automation/reporting
- [ ] CONNECT → IDENTIFY → DISCOVER → DTC → FREEZE FRAME → READINESS → LIVE DATA → MONITORS → EV TESTS → ANALYZE → REPAIR ESTIMATE → REPORT
- [ ] Evidence aggregation
- [ ] Report model
- [ ] Supported-only PASS/FAIL
- [ ] Repair-cost summary
- [ ] Vehicle scope and confidence display

## Phase 10 — Remote monitoring and automation
- [ ] Background monitoring
- [ ] Local/remote telemetry
- [ ] MQTT
- [ ] Home Assistant
- [ ] Notification rate limits/cooldowns
- [ ] JSON/YAML rule engine
- [ ] Rule replay/dry-run
- [ ] Audit log
- [ ] Historical telemetry
- [ ] User dashboard/widgets
- [ ] Verified-telemetry triggers
- [ ] One-tap profile-driven AUTO TEST
- [ ] Charge-cost / vampire-drain / geofencing

## Phase 11 — Other vehicles
- [ ] Generic OBD-II profile
- [ ] VAG profiles
- [ ] Hyundai/Kia
- [ ] BMW
- [ ] Mercedes
- [ ] Renault/Dacia
- [ ] Nissan
- [ ] Mitsubishi
- [ ] Toyota/Ford/GM/Stellantis/Volvo/Polestar

## Phase 12 — Isolated WRITE / service framework
- [x] UDS service risk classification
- [x] Capability gate foundation
- [x] DTC clear classified as state-changing
- [x] Experimental command dry-run scaffold
- [ ] UDS execution framework
- [ ] Session control / Security Access
- [ ] Read/write identifiers in isolated layer
- [ ] RoutineControl in isolated layer
- [ ] Explicit confirmation UI
- [ ] Per-vehicle capability matrix
- [ ] Safety review
- [ ] Simulator-first validation
- [ ] No unverified CAN control commands

## Phase 13 — Integrated automotive oscilloscope
- [x] Capability and capture model
- [x] Measurements/triggers/ring buffer
- [x] Frequency/period/duty/RMS foundations
- [x] Viewer interaction model
- [x] CAN/UDS/DTC correlation foundation
- [x] CSV/replay/multi-channel synchronization
- [ ] Direct DiagnosticEventStream adapter
- [ ] Verified measurement hardware path
- [ ] Electrical-limit enforcement
- [ ] Automotive-safe isolation profile

## Quality gate
A feature is complete only when code, unit tests, simulator/replay coverage, provenance, verification state and documentation agree. Unsupported data remains explicitly unavailable/unknown; it is never converted into a guessed value or diagnosis.
