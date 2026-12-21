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
- [x] Inventory active Android CAN/diagnostic TX surfaces and callers: WiCanTransport.send(ByteArray) was generic; Elm327Session accepted arbitrary text; IsoTpSession exposed an injected CAN-frame sender but has no active caller; SLCAN codec serialization has no live TX caller.
- [ ] Run Android unit tests/build and record exact commit SHA + results. Latest Android CI run for current changes is queued; no green run confirmed.

### Phase 1 — command boundary and typed action model
- [x] Add an isolated, default-deny Verified CAN policy gate with no raw-frame payload surface.
- [x] Add unit tests for denial and narrowly scoped policy acceptance.
- [x] Add provider-neutral typed action definitions and an initial capability catalogue; physical actions remain unavailable.
- [x] Require exact typed vehicle preconditions, monotonic state timestamp/freshness, explicit confirmation and healthy transport before a physical action can reach a provider executor.
- [x] Add Tesla Fleet API readiness evaluation for least-privilege scopes, token expiry, Europe region, TLS-verified proxy and virtual-key pairing; this does not enable commands.
- [x] Add versioned semantic button profile/event models, replay checks and action-registry validation.
- [x] Add WiCAN PRO firmware identity/API-level and health JSON parsers for documented read-only endpoints.
- [ ] Run Android unit tests/build and fix any compile or test failures. (In progress; latest changes are queued/running in CI.)
- [x] Add provider-neutral action definitions, typed parameter schemas, capability state and action results.
- [x] Add tests proving the executor contract exposes no generic raw-frame/payload method.
- [x] Add simulator-only command execution contract; no physical TX.

### Phase 2 — button foundation
- [x] Define versioned device/profile/gesture/event schema.
- [x] Implement local simulator and profile validator.
- [x] Add core BLE HID usage-to-semantic-event adapter with paired-device allowlist model and counter restoration from persistent replay state.
- [x] Add a one-time first-launch runtime permission flow: Android 12+ requests BLUETOOTH_SCAN and BLUETOOTH_CONNECT together; Android 8–11 requests ACCESS_FINE_LOCATION. The app records that the initial request was made, never automatically repeats a denied request, and links to app settings when permissions are missing. Android controls the exact system-dialog grouping.
- [x] Add bounded 12-second Android BLE discovery, visible device list and explicit local selection, prioritizing advertisements containing HID service UUID 0x1812. Discovery/selection only; no GATT connection, bond verification or HID report ingestion yet.
- [x] Specify secure BLE GATT provisioning and USB-C PC configuration protocol (architecture only; hardware-specific UUIDs and framing remain pending).
- [x] Implement atomic profile storage with explicit missing/corrupt/unsupported results, canonical SHA-256/read-back verification, SQLite durable replay counters/event-ID deduplication and counter restoration.
- [ ] Complete device-side counter persistence, authenticated BLE event transport and end-to-end profile rollback tests.
- [ ] Evaluate exact hardware SKUs only after confirming chipset, open firmware, USB data, BLE profile and battery/power.

### Phase 3 — WiCAN PRO and MQTT
- [ ] Record exact device firmware version, hardware revision, active bus mapping and configured interfaces (requires live connection to the user's adapter).
- [x] Disable global cleartext HTTP traffic in Android manifest; WiCAN PRO API client remains HTTPS-only.
- [x] Select a narrow documented firmware-6 transport contract: pinned HTTPS; no HTTP downgrade.
- [x] Implement read-only identity/health API orchestration, Android TLS certificate pinning and Android Keystore token vault. Device connection and real hardware response remain untested.
- [ ] Implement passive CAN capture and read-only vehicle-state acquisition first.
- [ ] Add MQTT over TLS, per-device credentials, event IDs, deduplication, stale/replay rejection and Home Assistant integration.
- [ ] Keep J2534 and raw transmit tools outside normal action flows.

### Phase 4 — automation engine
- [x] Add an ordered workflow runtime that emits only typed semantic action requests.
- [x] Add deterministic delay steps, typed fresh vehicle preconditions, transport-health checks, explicit confirmation, cancellation and action-result correlation.
- [x] Add versioned button event-to-workflow routing with profile revision checks, bounded event-ID deduplication, freshness checks and monotonic debounce.
- [ ] Add signal hysteresis, quiet hours and durable workflow-run idempotency.
- [ ] Add durable versioned persistence, atomic writes, corruption detection and backup/restore.
- [ ] Preserve data-quality gates and dry-run/replay parity.
- [ ] Add an editor and auditable execution history.

### Phase 5 — Tesla Fleet API
- [x] Research official OAuth, client-secret, virtual-key, regional endpoint and proxy requirements; document secure backend architecture and unresolved trunk-actuation semantics in docs/TESLA_FLEET_API_PROVIDER_PLAN.md.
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
- [ ] Produce signed/reproducible APK and publish exact artifact path only after successful build. (CI now uploads a debug APK artifact on success; this is not a signed release build.)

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
- The app has a pinned HTTPS read-only identity/health client and encrypted token vault, but neither has been connected to a live device session. BLE Android work currently discovers nearby BLE devices only; it does not connect or ingest HID reports.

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
- No approved CAN transmit implementation or command exists. Active Android ELM/UDS paths are constrained to read-only requests; SLCAN is receive-only.
- Rear-trunk close remains unavailable; unattended closure remains disabled.
- CI has not yet been confirmed green; no APK release artifact is claimed.


## Progress update — 2026-12-21 (continued)

### Transport safety boundary
The active Android transport was audited beyond the new button layer. The former public WiCanTransport.send(ByteArray) allowed arbitrary bytes, and Elm327Session.command(String) passed arbitrary text through. These have now been narrowed:
- WiCanTransport.send accepts only ReadOnlyDiagnosticRequest.
- The request parser allows a small explicit ELM adapter command allowlist and read-only OBD services (01/02/03/05/06/07/09/0A); OBD clear/control services, UDS write/programming services, arbitrary AT commands and raw frames are rejected.
- TcpWiCanTransport permits outbound requests only in ELM327 mode. SLCAN_RAW is receive-only.
- IsoTpSession and UdsClient are internal to the core module; UdsClient is restricted to read-only UDS services (0x19/0x1A/0x22/0x23) and has a regression test. Neither has a discovered production caller.
- The root legacy core/ and src/ trees are not included in android/settings.gradle.kts; the active Android build includes only :app, :core, and :simulator. Their separate legacy code still needs a dedicated archival/build-entrypoint review before being classified as dormant.

Protocol specification: docs/BUTTON_DEVICE_CONFIGURATION_PROTOCOL.md.

### Additional implemented files
- ActionExecution.kt: typed semantic action request/result, exact-provider routing, parameter/confirmation validation, simulator-only executor.
- AutomationWorkflowEngine.kt: ordered delay/precondition/confirmation/action state machine with cancellation and action-result matching. It is currently in-memory only.
- ButtonProfileCodec.kt: deterministic profile JSON, SHA-256 profile identity and read-back verification; durable replay-store interface added.
- BleHidInputAdapter.kt: allowlisted HID usage to semantic gesture conversion; Android BLE bond/scan integration remains pending.
- WiCanProReadOnlyClient.kt and AndroidPinnedHttpsTransport.kt: fixed GET-only API, user-approved certificate pin, per-app token and actual TLS leaf-certificate pin check.
- AndroidWiCanTokenVault.kt: AES-GCM token storage backed by Android Keystore.
- ReadOnlyDiagnosticRequest.kt: strict read-only ELM command allowlist replacing generic byte-array TX.

### Tesla Fleet API findings
Official Tesla documentation confirms:
- Third-party access uses OAuth bearer tokens and scopes such as vehicle_device_data and vehicle_cmds.
- Vehicle commands require a virtual key installed on the vehicle; commands are signed with the corresponding private key. Tesla recommends its Vehicle Command Proxy / Vehicle Command Protocol path rather than assuming unsigned legacy REST commands will work.
- The virtual-key public key must be hosted at the app's registered domain's /.well-known/appspecific/com.tesla.3p.public-key.pem path, and the user must pair it to the vehicle.
- Fleet API is region-specific; Czechia is listed under Europe.
- No OAuth, virtual-key registration/pairing, signing, or live command is implemented yet. Do not mark the Tesla trunk action available until those prerequisites and exact command/read-back semantics are tested.
Official references: https://developer.tesla.com/docs/fleet-api/authentication/overview ; https://developer.tesla.com/docs/fleet-api/virtual-keys/developer-guide ; https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-commands ; https://developer.tesla.com/docs/fleet-api/getting-started/regions-countries

### Current CI
Latest CI for the most recent source commit is queued/running in GitHub Actions; the current branch has several superseded runs still in progress, so use the newest run tied to the latest source SHA. CI now compiles the simulator library as well as core tests and the app, and uploads a debug APK only after a successful build. Earlier failures were traced to:
- stale DtcKnowledgeEntry test usage;
- invalid ByteArray test literals;
- a Compose drawLine call missing its color parameter;
- further compilation checks required after the typed transport interface change.
No green CI, APK, or real-device test is claimed.


### Permission UX update — 2026-12-21

- The first launch requests all runtime permissions required for BLE discovery in one `RequestMultiplePermissions` operation. On Android 12+ the app requests SCAN and CONNECT together; on Android 8–11 it requests legacy location permission (legacy Bluetooth declarations are install-time normal permissions).
- The request is made once and recorded in app-private preferences. If the user denies it, the app does not repeatedly show permission dialogs; BLE discovery remains unavailable until the user changes the permission in Android app settings. The UI provides a direct settings shortcut.
- Network/Wi-Fi permissions in the manifest are normal permissions and do not produce runtime permission dialogs. No unrelated camera, microphone, contacts, SMS, or location permission is requested on Android 12+.
- Android may group or split system UI according to OS version/vendor; the app can issue one combined request but cannot force the OS to render exactly one visual dialog.


### Permission-flow hardening — 2026-12-21
- The one-time BLE permission request flag is now persisted only after Android returns the permission-result callback. If the process is terminated while the system dialog is still pending, the next launch can safely offer the initial request again; after a completed grant/denial result, the app does not automatically repeat it.
- Commit: `82ec16d557b30d6dc294c9a1815cdfd88a96cdd6`.
- This is a source change only; Android CI must pass before the flow is treated as build-verified.


## Progress update — 2026-12-21 (BLE GATT inspection)

### Point 1 — Android CI verification
- Latest Android core CI run observed: `50746103177`, commit `82ec16d557b30d6dc294c9a1815cdfd88a96cdd6`.
- At the time of this update the run was still `queued`; no green build or verified APK is claimed.
- The CI workflow builds `:app:assembleDebug` and uploads the debug APK only after a successful build. The queued run does not include the later GATT commits, so a new Android CI run must verify the current HEAD.
- Feature Architect workflow failures are separate from Android core CI and are not treated as Android build failures.

### Point 2 — Read-only BLE GATT connection and service discovery
- Added `AndroidBleHidGattClient.kt` with connect/disconnect lifecycle, a 20-second timeout, connection/error states, and GATT service discovery.
- The app displays service UUIDs, primary/secondary status, characteristic UUIDs and declared READ/WRITE/NOTIFY/INDICATE properties.
- It does **not** read or write characteristics/descriptors, subscribe to notifications, explicitly pair/bond, ingest HID reports, or trigger vehicle actions.
- Discovery UI now allows the user to select a BLE device and explicitly start/stop this read-only GATT inspection. The connection is closed when leaving the discovery screen.
- This is source implementation only. Actual device compatibility and HID report availability remain unverified until tested with the user's physical BLE device. Some HID peripherals may be managed by Android's system HID stack or may require security before exposing useful GATT data.
- Next gate: green Android CI on the current HEAD, then controlled physical-device inspection. Do not implement report subscriptions or button-to-vehicle actions until the actual service/characteristic layout and security requirements are established.


### CI queue status after BLE GATT changes
- Android CI run `50747483187` targets the latest Android source commit `18b4c445a3fbe2f6e38c1763e2761e1ef5cb13bd`.
- At the latest check, the run and its `core-tests` job were still `queued`; no runner had started the build. Earlier Android runs were also queued.
- Current branch HEAD is `8d960d64632243f8877ee540d069747d5b7389b8` (roadmap-only commit after the Android source commit). Since the workflow watches `android/**`, run `50747483187` covers the current Android source files.
- CI outcome remains **pending**. No APK has been generated or downloaded/verified in this task.
