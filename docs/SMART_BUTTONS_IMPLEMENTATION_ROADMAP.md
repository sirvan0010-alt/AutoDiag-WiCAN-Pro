# Smart Buttons, Automation and Tesla Actions — implementation roadmap

**Branch:** `feature/verified-can-tx-programmable-buttons`  
**Vehicle target:** Tesla Model Y Performance, model year 2023  
**Adapter:** WiCAN PRO  
**Plan date:** 2026-12-20

## Current evidence and constraints

- [VERIFIED IN REPOSITORY] The Android Gradle build is rooted at `android/` and includes `:app`, `:core`, and `:simulator` (`android/settings.gradle.kts`). The active automation foundation is therefore `android/core`.
- [VERIFIED IN REPOSITORY] `android/core` already contains typed semantic signals, rule evaluation, edge detection, data-quality/freshness checks, session processing, notification cooldown and audit events.
- [VERIFIED IN REPOSITORY] The active evaluator blocks `WRITE_COMMAND`; do not weaken that boundary.
- [VERIFIED IN REPOSITORY] A second, older evaluator exists under root `src/main/kotlin`. It is not included by the Android settings file. Do not delete it until CI, scripts and other build entry points have been checked.
- [USER CONFIRMED] The adapter is WiCAN PRO and the user reports that its firmware is current. The exact version string has not yet been read from the device.
- [OFFICIAL SOURCE CHECKED 2026-12-20] MeatPi's release page lists WiCAN PRO `6.0.0-beta.19` as the latest public pre-release (17 Dec 2026). Official docs still describe firmware 6 as beta and stable 4.52 as the legacy stable line. Do not infer the installed version from the phrase “latest firmware”; record the About-page version before choosing a transport/API.

## Architecture decisions

1. Keep one authoritative automation engine in `android/core`.
2. Keep the existing read-only evaluator read-only.
3. Add a provider-neutral typed action registry. Providers are distinct: Tesla Fleet API, Verified WiCAN CAN, Local Android, MQTT/Home Assistant, and Unsupported.
4. Implement a separate CAN command policy gate. No UI, button, automation or generic transport may send arbitrary frames.
5. The policy gate accepts only a semantic action backed by an exact vehicle/software/bus-scoped evidence record, approved verification state, fresh/satisfied preconditions, explicit operator confirmation, explicit TX enablement, healthy transport and a read-back signal.
6. No CAN command is approved merely by appearing in a DBC or passive capture. No rear-liftgate close frame is currently approved.
7. For actions documented by Tesla Fleet API, prefer Fleet API when OAuth scope, virtual-key signing and exact operation semantics are available. Never silently fall back to CAN.
8. Button firmware stores identity/profile/gesture semantics, not CAN payloads or executable vehicle commands.

## Delivery phases

### Phase 0 — repository and safety baseline
- [x] Confirm Android Gradle module inclusion and identify the active automation package.
- [x] Confirm the existing evaluator blocks write actions.
- [ ] Inspect all CI workflows, scripts and build entry points before classifying root `src/` as dormant.
- [ ] Inventory every CAN TX-capable method and its callers.
- [ ] Run baseline Android unit tests/build and record exact commit SHA + results. (CI is currently failing; see latest run status below.)

### Phase 1 — command boundary and typed action model
- [x] Add an isolated, default-deny Verified CAN policy gate with no raw-frame payload surface.
- [x] Add unit tests for denial and narrowly scoped policy acceptance.
- [x] Add provider-neutral typed action definitions and an initial capability catalogue; physical actions remain unavailable.
- [x] Add versioned semantic button profile/event models, replay checks and action-registry validation.
- [x] Add WiCAN PRO firmware identity/API-level and health JSON parsers for documented read-only endpoints.
- [ ] Run Android unit tests/build and fix any compile or test failures. (In progress; prior CI failures exposed unrelated stale imports and type mismatches.)
- [x] Add provider-neutral action definitions, typed parameter schemas, capability state and action results.
- [x] Add tests proving the executor contract exposes no generic raw-frame/payload method.
- [x] Add simulator-only command execution contract; no physical TX.

### Phase 2 — button foundation
- [x] Define versioned device/profile/gesture/event schema.
- [x] Implement local simulator and profile validator.
- [x] Add core BLE HID usage-to-semantic-event adapter with paired-device allowlist model. Android BLE scan/bond enforcement and physical-device integration remain pending.
- [ ] Specify secure BLE GATT provisioning and USB-C PC configuration protocol.
- [ ] Add durable replay protection, device identity, profile hash/read-back and rollback tests. (Profile SHA-256/read-back codec and durable replay-store contract added; concrete persistent Android store and rollback tests remain pending.)
- [ ] Evaluate exact hardware SKUs only after confirming chipset, open firmware, USB data, BLE profile and battery/power.

### Phase 3 — WiCAN PRO and MQTT
- [ ] Record exact device firmware version, hardware revision, active bus mapping and configured interfaces (requires live connection to the user's adapter).
- [x] Select a narrow documented firmware-6 transport contract: pinned HTTPS; no HTTP downgrade.
- [x] Implement read-only identity/health API orchestration and Android TLS certificate pinning. Device connection and real hardware response remain untested.
- [ ] Implement passive CAN capture and read-only vehicle-state acquisition first.
- [ ] Add MQTT over TLS, per-device credentials, event IDs, deduplication, stale/replay rejection and Home Assistant integration.
- [ ] Keep J2534 and raw transmit tools outside normal action flows.

### Phase 4 — automation engine
- [ ] Extend the authoritative engine with typed event triggers and multiple ordered actions.
- [ ] Add timers, debounce, hysteresis, cancellation, idempotency and quiet hours.
- [ ] Add durable versioned persistence, atomic writes, corruption detection and backup/restore.
- [ ] Preserve data-quality gates and dry-run/replay parity.
- [ ] Add an editor and auditable execution history.

### Phase 5 — Tesla Fleet API
- [ ] Implement OAuth and least-privilege scopes.
- [ ] Implement secure token storage and official vehicle-command signing/virtual-key enrollment.
- [ ] Read vehicle state first and enforce freshness.
- [ ] Add only documented commands with explicit confirmation and read-back.
- [ ] Test with mocks/simulator before any stationary vehicle validation.

### Phase 6 — evidence-backed CAN TX
- [ ] Maintain a command evidence register with exact Model Y build/software/bus scope.
- [ ] Verify WiCAN channel/pin mapping and TX transport on bench.
- [ ] Require source provenance, command semantics, preconditions, rate limits, read-back and safety review.
- [ ] Validate only in simulator/bench first, then a controlled stationary test with an abort plan.
- [ ] Keep all unknown/incompletely decoded actions disabled.

### Phase 7 — user-facing features and release
- [ ] Add PC/mobile profile editor.
- [ ] Add rear-liftgate delayed-close flow with cancellation and explicit final confirmation; unattended close remains disabled unless separately approved.
- [ ] Run full CI, regression and security tests.
- [ ] Produce signed/reproducible APK and publish exact artifact path only after successful build.

## Current implementation commits

- `VerifiedCanCommandGate.kt`: policy-only CAN gate; no transport or raw-frame method.
- `ActionRegistry.kt`: provider-neutral typed action catalogue; rear trunk CAN action remains NOT_VERIFIED.
- `ProgrammableButtonEvent.kt` and `ButtonProfileValidator.kt`: versioned semantic event/profile, replay guard and action allowlist validation. Replay cache is bounded in memory; durable replay counters remain future work.
- `WiCanProApiModels.kt`: parses documented `GET /api/info` identity and `GET /api/status` health fields; no HTTP client, credentials or transmit code is included yet.
- Unit tests were added for each model/policy area. They have not yet been executed by a local Gradle build or a confirmed GitHub Actions run.

## WiCAN PRO firmware/API findings (official documentation checked 2026-12-20)

- Latest public pre-release: `6.0.0-beta.19`, release commit `bc547d2`, published 2026-12-17.
- Firmware 6 is explicitly beta; stable line remains 4.52. Do not silently force a firmware upgrade.
- The API's `GET /api/info` returns `device_type`, `model`, `hw_version`, `fw_version`, `device_id`, and `api_level`. The app checks device type and API level before enabling firmware-6-specific integration.
- `GET /api/status` provides live health bits and counters. It is suitable for diagnostics, not proof of vehicle state unless a specific signal is sourced and freshness-checked.
- Firmware 6 supports HTTP API over Wi-Fi and paired BLE. BLE pairing uses a user-defined six-digit passkey, allows a short pairing window, and only one phone at a time; while BLE is connected, Wi-Fi station connectivity may pause due to shared radio arbitration.
- Since beta.18, HTTPS/WSS is available; with admin password protection, requests use Bearer password/app token or session cookie. Prefer a per-app token and secure storage; never log secrets. Do not assume HTTP is protected on a trusted LAN.
- Since beta.19, an admin password is required and the latest Home Assistant integration is needed. The firmware release notes warn about configuration/setup steps when migrating from 4.x.
- The app currently only parses read-only identity/health JSON. No device network connection or API credentials are implemented.

## Initial action/provider matrix

| Action family | First provider | CAN status | Notes |
|---|---|---|---|
| Rear/frunk open/close | Tesla Fleet API | NOT_APPROVED | Verify exact close semantics and read-back; no guessed frame |
| Lock/unlock | Tesla Fleet API | NOT_APPROVED | OAuth, signing and state freshness required |
| Charging start/stop/limit | Tesla Fleet API | NOT_APPROVED | Verify endpoint/scopes/capability |
| Climate, defrost, Dog/Camp | Tesla Fleet API | NOT_APPROVED | Capability and freshness checks |
| Windows vent/close | Tesla Fleet API if constraints satisfied | NOT_APPROVED | Location and vehicle constraints |
| Mirrors/lights/seats | Capability research first | UNKNOWN | No assumed API/CAN support |
| Capture, diagnostics, reports | Local Android | NOT_APPLICABLE | Read-only |
| Garage/home scenes | MQTT/Home Assistant | NOT_APPLICABLE | Authenticated event/action schema |
| Steering, braking, acceleration, Autopilot control | EXCLUDED | EXCLUDED | Outside project scope |

## Acceptance criteria

- Unknown or mismatched vehicle scope is denied.
- No raw CAN payload or arbitrary frame method is exposed by the policy API.
- An approved policy decision requires all gates; any single missing gate denies.
- Duplicate request IDs and rate-limit violations are denied.
- Read-only automation continues to work independently of the CAN policy gate.
- No physical CAN transmission occurs in this phase.
- CI status is always tied to the exact commit SHA.

## Official WiCAN references

- [WiCAN PRO manual and firmware distinction](https://docs.meatpi.com/wican-pro/)
- [Firmware update and installed-version check](https://docs.meatpi.com/wican-pro/firmware/update/)
- [Official firmware releases](https://github.com/meatpiHQ/wican-fw/releases)
- [WiCAN PRO hardware datasheet](https://docs.meatpi.com/wican-pro/hardware/datasheet/)
- [WiCAN PRO CAN Monitor](https://docs.meatpi.com/wican-pro/tools/can-monitor/)

**Current status:** Phase 0 partial; Phase 1 foundations added (CAN policy gate, action catalogue, semantic button profiles and WiCAN identity/health parsing). No Android build or CI pass is yet confirmed. No physical CAN TX, Fleet API call, BLE pairing or vehicle command test is claimed.


## Progress update — 2026-12-21

Additional implementation on this branch:
- `ActionExecution.kt`: provider-neutral semantic request/result contract, exact provider routing, registry/parameter/confirmation checks, and simulator-only executor. No raw frame or payload method is exposed.
- `ButtonProfileCodec.kt`: deterministic versioned JSON profile encoding, SHA-256 profile identity and read-back verification.
- `ButtonReplayStateStore`: atomic durable replay-state storage contract; Android persistence implementation is still pending.
- `BleHidInputAdapter.kt`: allowlisted HID usage-to-gesture conversion. Android Bluetooth scanning, bond verification, and real HID report integration are still pending.
- `WiCanProReadOnlyClient.kt`: fixed GET-only API client requiring a user-verified certificate fingerprint and per-app token. `AndroidPinnedHttpsTransport.kt`: Android HTTPS transport pins the actual peer leaf-certificate SHA-256, checks certificate validity, retains hostname verification, disables redirects and has no cleartext fallback.
- CI fixes: stale imports in `LiveDataScreen.kt`, live-data PID registry mismatch and flow import in `LiveDataViewModel.kt`, stale repair-intelligence test model, and CAN frame test byte typing.

### Current CI status
The latest CI run observed during this update is `50707724446` on commit `7e5830ee605682e2d5749f831712117daf517d41`. It was still in progress at the time of this documentation update; do not mark build/tests as passed until GitHub reports a successful conclusion. Earlier run `50707136712` failed because the Outlander enum had not yet been present in the commit being built; subsequent changes add it, but a later successful run is still required.

### Current safety status
- No real WiCAN PRO has been connected by this implementation.
- No firmware version has been read from the user's adapter.
- No BLE HID device has been paired or physically tested.
- No Tesla Fleet API OAuth, virtual-key signing, or vehicle command is implemented.
- No CAN transmit implementation or approved CAN command exists.
- Rear-trunk close remains unavailable; unattended closure remains disabled.
- CI has not yet been confirmed green; no APK release artifact is claimed.
