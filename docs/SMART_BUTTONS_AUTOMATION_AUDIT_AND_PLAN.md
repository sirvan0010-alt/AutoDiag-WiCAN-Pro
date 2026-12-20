# Smart Buttons & Automation — repository audit and implementation plan

**Audit date:** 2026-12-20  
**Audited base:** `main` (repository default branch)  
**Planning branch:** `feature/smart-buttons-dual-transport-plan`  
**Scope:** S3XY Buttons 6.8.2 reference extraction, current Android automation core, WiCAN transport, external physical buttons over BLE and Wi-Fi, MQTT/Home Assistant, Tesla Fleet API separation.

## 1. Executive conclusion

AutoDiag already contains a useful deterministic, read-only automation foundation. The main missing work is not another evaluator: it is the product/runtime layer connecting physical button events, persistent user-defined actions, automation rules, live verified signals, Android lifecycle and external integrations.

The repository already documents a Sexy Button-style layer in `docs/AUTOMATION_AND_SEXY_BUTTON.md`. This plan is an implementation-oriented audit addendum, not a replacement for that architecture.

**Non-negotiable boundaries**

1. Controlled CAN TX is now in scope, but only through a dedicated allowlisted command provider with verified vehicle/firmware/bus scope, preconditions, rate limits, explicit consent, state read-back and audit. No arbitrary frame editor, guessed IDs, replay or unrestricted macros.
2. Read-only diagnostics and state-changing vehicle-control commands are separate typed capabilities. The latter must never be smuggled through diagnostic request paths.
3. Tesla Fleet API remains a separate provider. Verified local CAN control may coexist as a separate provider; never silently fall back between transports.
4. BLE/Wi-Fi input devices are untrusted event sources. Pairing, allowlisting, debounce, replay protection where applicable, rate limits and audit events are required.
5. A S3XY capability name observed in an APK is not proof that the action is supported by this vehicle, firmware, market or API.

## 2. Current repository findings

### 2.1 S3XY reference extraction — present

The repository contains:
- `docs/S3XY_6_8_2_REFERENCE.md`
- `docs/S3XY_6_8_2_ACTIONS.md`
- `diagnostic-data/references/s3xy_buttons_6_8_2.json`
- `docs/COMPETITOR_APP_FEATURE_AUDIT.md`

The extraction records action metadata, single/double/long press collections, custom properties, confirmation flags, device surfaces (Commander, Dash, Knob, Stalks, Strip), automation-setting families and vehicle-action vocabulary.

The inventory is **OBSERVED_STATIC**. It does not prove runtime behavior or a Tesla Model Y 2023 command mapping. Existing provenance and no-copy policy must be retained.

### 2.2 Automation core — partial implementation exists

Inspected Android sources:
- `android/core/src/main/java/com/autodiag/core/automation/AutomationRule.kt`
- `AutomationEdgeDetector.kt`
- `AutomationSession.kt`
- `AutomationDataQualityGate.kt`
- `AutomationNotification.kt`
- `android/core/src/main/java/com/autodiag/core/live/ObdAutomationBridge.kt`
- `ObdSemanticSignalAdapter.kt`

Confirmed foundations:
- typed semantic signals and numeric conditions;
- deterministic rule evaluation;
- transition/edge detection;
- stale, missing and future timestamp rejection;
- notification cooldown/rate limiting;
- audit events;
- replay-friendly session processing;
- WRITE_COMMAND blocked by the read-only evaluator;
- explicit promotion of a limited registered SAE J1979 Mode 01 PID set.

Important limitations:
- the inspected rule model currently represents one action per rule;
- it is numeric-signal oriented and does not yet model the complete event/trigger vocabulary required by physical buttons, charging transitions, location, schedules and device connectivity;
- no complete user-facing button/action editor was found;
- no complete persistent user rule/button configuration store was found;
- no production BLE external-button input path was found in the indexed Android source;
- no production Wi-Fi button/MQTT event input path was found in the indexed Android source;
- no complete Home Assistant/MQTT runtime integration was found in the inspected implementation paths.

### 2.3 Duplicate/legacy automation architecture — investigate before extending

The repository search also found an older implementation at:
- `src/main/kotlin/com/autodiag/wican/core/automation/AutomationEngine.kt`

The newer Android implementation is under:
- `android/core/src/main/java/com/autodiag/core/automation/`

Before feature implementation, identify Gradle module inclusion, callers, tests and package ownership. Choose one authoritative engine. Do not copy features between both implementations or keep two rule semantics alive accidentally. If the older tree is unused, mark it legacy or remove it only after confirming build references and history.

### 2.4 WiCAN transport — useful foundation, not a button stack

Inspected:
- `core/src/main/kotlin/com/autodiag/wican/core/transport/WiCanTransport.kt`
- `core/src/main/kotlin/com/autodiag/wican/core/transport/TcpWiCanTransport.kt`
- `android/app/src/main/java/com/autodiag/wican/viewmodel/ConnectionViewModel.kt`

The application has TCP transport paths for ELM327 and SLCAN/raw CAN plus simulator and capture/monitor foundations. The generic transport exposes a send method, so default-deny TX policy must be enforced above and below the raw CAN path; only the reviewed command provider may use TX.

The existing WiCAN architecture document describes Wi-Fi/BLE/USB, MQTT, Home Assistant and the physical device button as device/firmware capabilities. That does not mean the Android app already implements an external BLE button service or MQTT event consumer.

### 2.5 Tesla provider — keep it independent

No complete official Fleet API OAuth/Vehicle Command provider was found in the inspected Android source. Implement it as a separate module/provider, never as a feature of the CAN transport.

Tesla's current official documentation states that Vehicle Commands require an installed application virtual key and signed commands; the Vehicle Command Proxy signs requests before forwarding them. The generic `signed_command` endpoint uses the Tesla Vehicle Command Protocol. Legacy command endpoints are being phased out for vehicles that require the protocol. See:
- https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-commands
- https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-endpoints
- https://developer.tesla.com/docs/fleet-api/authentication/overview
- https://developer.tesla.com/docs/fleet-api/announcements

Fleet API requires registered application credentials, OAuth tokens and scopes. Do not store a Tesla password. Keep tokens in Android secure storage and provide revocation/disconnect.

## 3. S3XY feature comparison and AutoDiag target

| S3XY observed feature family | AutoDiag status / target | Priority |
|---|---|---:|
| Single / double / long press | Static reference exists; generic button gesture engine missing | P0 |
| Action metadata, custom properties, confirmation | Define typed ActionDefinition and parameter schema | P0 |
| Button assignment, save, try, search/filter | Build editable Quick Actions catalogue | P1 |
| Commander / Knob / Stalks / Strip / Dash | Reference only; do not clone vendor protocol; support generic inputs first | P2 |
| Actions on reverse / approach | Event triggers only when a verified semantic signal or permitted location event exists | P2 |
| Auto window drop / mirror camera / suspension-by-gear | Document as unsupported until exact vehicle/API capability exists | P3 |
| Battery preheat / charging automation | Read/notify/log locally first; control only via separate authorized Tesla provider | P2/P3 |
| Climate / Camp / Dog Mode | Candidate official Fleet API action, separate command provider and confirmation | P3 |
| Lock / unlock / frunk / trunk / charge port | Candidate official Fleet API action, confirmation + state verification | P3 |
| Windows vent/close, Sentry, lights flash | Candidate official API actions where supported; never CAN injection | P3 |
| Autopilot, lane keeping, blind-spot, speed actions | Do not implement as button actions in this project phase; safety-critical and not established by static extraction | Excluded |
| Ambient-light Strip effects | Requires compatible lighting hardware/provider; not a vehicle CAN feature | P4 |
| Automation history / audit | Core audit foundation exists; add persistent UI/history and input-source metadata | P1 |

S3XY's extracted names are a reference catalogue only. Every AutoDiag action must separately declare provider, vehicle scope, capability state, required permissions, safety class, confirmation requirement, and evidence references.

## 4. Target architecture

```text
 BLE HID / approved BLE GATT button ─┐
 Wi-Fi MQTT / authenticated webhook ─┼─> ButtonInputProvider
 WiCAN physical button event (if exposed) ┘          |
                                                     v
                                         Gesture / Event Normalizer
                                         short / double / long / hold
                                                     |
                                                     v
                                           Action Registry
                                         typed + parameterized
                                                     |
                         ┌───────────────────────────┴────────────────────┐
                         v                                                v
                Local Read-only Actions                         Automation Engine
                snapshot / log / test / report             triggers / conditions / timers
                dashboard / notification                    cooldown / hysteresis / audit
                         |                                                |
                         v                                                v
                 WiCAN RX diagnostics + gated CAN TX             MQTT / Home Assistant
                 verified signal providers                       notifications / history

            Separate, optional vehicle-control provider:
                    Tesla Fleet API Provider
                    OAuth + virtual key / signed command
                    capability + consent + confirmation + audit
```

### 4.1 Input providers

**BLE**
- First support standard BLE HID buttons/keyboards where Android exposes them as input events; this avoids inventing a proprietary GATT protocol.
- Add a pluggable GATT provider only for documented/authorized device profiles.
- Device registry: stable device identity, user label, allowed gestures, last-seen, connection status and trust state.
- Pairing/allowlisting must be explicit. Reconnect safely and handle Android permission/background restrictions.
- Never accept arbitrary payload strings as executable commands.

**Wi-Fi**
- Prefer MQTT over a local broker with TLS and per-device credentials.
- Define a strict versioned JSON event schema, topic allowlist, device ID, event ID, timestamp and bounded payload.
- Optional local webhook only if authenticated, rate-limited and bound to the local network or a secure pairing secret.
- Deduplicate event IDs and reject stale/future or malformed events.
- Do not expose an unauthenticated control listener to the internet.

**WiCAN physical button**
- Implement only if the installed firmware exposes a documented button event over a supported interface. Otherwise show NOT_AVAILABLE; do not infer an event protocol.

### 4.2 Gesture model

Required gestures:
- SHORT_PRESS
- DOUBLE_PRESS
- LONG_PRESS
- HOLD_START / HOLD_REPEAT / HOLD_END (optional, later)
- disconnected/invalid input must never execute a stale queued action.

Use a monotonic clock for double-press windows and debounce. Make timing configurable per device but bounded. Resolve ambiguous sequences deterministically. Provide a live “test button” screen that displays detected gestures without executing actions.

### 4.3 Action registry

Initial local actions:
- save diagnostic snapshot;
- start/stop read-only CAN capture;
- start/stop battery/charging log;
- run profile-driven read-only health test;
- create bookmark/event;
- open a selected dashboard;
- generate/export a report;
- publish a predefined MQTT/Home Assistant event;
- send a local notification.

Each action definition needs:
- stable ID and schema version;
- localized label/description/icon key;
- typed parameter schema and validation;
- provider ID;
- required capabilities and vehicle scope;
- safety class;
- confirmation policy;
- timeout/cancellation policy;
- result model and audit metadata.

No arbitrary command-string action, raw CAN payload editor or hidden command macro is allowed in the read-only action catalogue.

### 4.4 Automation engine extension

Extend the existing engine instead of building another one:
- multiple ordered actions per rule;
- typed event triggers as well as semantic numeric signals;
- AND/OR condition groups with bounded complexity;
- rising/falling edge, state change, threshold crossing and schedule triggers;
- debounce, hysteresis, cooldown, quiet hours and rate limits;
- per-signal freshness/quality gate;
- rule versioning and migration;
- dry-run/replay preview;
- persistent execution history and audit;
- cancellation and idempotency.

Initial supported triggers should be limited to signals actually supplied by a verified provider: adapter connected/disconnected, capture state, standard OBD values where applicable, charging state/SOC only when a verified Tesla data provider supplies them, and user button events. Reverse, approach, door, Sentry and location triggers remain unavailable until their source and permissions are implemented.

### 4.5 Persistence and backup

Persist button profiles, pairings (not secrets in plain text), action assignments, rule definitions, schedules and execution history. Use versioned migrations, atomic writes, corruption detection and backup/restore. Do not silently replace invalid configuration with an empty set. Credentials and tokens must be stored separately in Android secure storage and excluded from exports/logs.

## 5. Tesla Model Y 2023 — provider boundaries

### WiCAN / local diagnostic path
- Passive raw CAN monitoring and capture remain supported.
- Read-only OBD requests, if required, are separately typed and allowlisted.
- Controlled CAN TX for verified actions is in scope through the Verified CAN Command Provider only.
- No arbitrary CAN writes, coding, reset, flashing, security access or guessed identifiers.
- Tesla CAN signal names/IDs are unavailable until independently evidenced and validated for the exact vehicle/software scope.

### Tesla Fleet API path
Potential candidate actions from Tesla's documented command surface include trunk actuation, charge-port door, climate preconditioning, climate keeper modes (including Camp/Dog), lock/unlock, Sentry, charge start/stop/limit, window vent/close, lights flash and HomeLink where equipped and authorized.

Before exposing any command:
1. confirm official API support for the exact operation;
2. implement OAuth scopes and token lifecycle;
3. provision and maintain the virtual key / signing path using Tesla's supported SDK or Vehicle Command Proxy;
4. verify vehicle awake/online and current state as needed;
5. show explicit action and consequence to the user;
6. execute once, handle timeout/uncertain result safely, then read back state;
7. record an audit entry without secrets.

No automatic rule may unlock doors, open doors/trunks/windows, change climate, start/stop charging or change security settings without a separate explicit opt-in and action-specific safety review. Driver-assistance actions remain excluded.

## 6. Implementation phases and acceptance criteria

### Phase 0 — architecture reconciliation (first)
- [ ] Map Gradle modules and all callers of both automation packages.
- [ ] Select one authoritative Automation Engine; mark/remove unused legacy implementation only after build-reference proof.
- [ ] Replace the blanket RX-only policy with typed CAN TX policy and identify every raw SLCAN send path.
- [ ] Add tests proving unregistered/raw CAN TX is rejected while registered providers can emit only reviewed templates.
- [ ] Keep passive capture, read-only OBD requests and state-changing CAN commands as separate capability types.
- [ ] Establish CI baseline: assembleDebug, unit tests, lint.

**Exit:** no duplicate runtime engine; raw CAN TX policy is test-enforced; existing diagnostics still pass.

### Phase 1 — button foundation
- [ ] Typed ButtonDevice, ButtonEvent, Gesture and DeviceTrust models.
- [ ] Gesture normalizer with deterministic short/double/long timing.
- [ ] Input provider interface and simulator provider.
- [ ] BLE HID provider.
- [ ] Pairing/allowlist and connection status UI.
- [ ] Button test screen; no action dispatch in test mode.
- [ ] Event deduplication, debounce, rate limit and audit.

**Exit:** simulator and at least one standard BLE HID button pass repeatable tests; no command string can be injected.

### Phase 2 — action catalogue and Quick Actions
- [ ] Typed ActionDefinition / ActionParameter / ActionResult.
- [ ] Initial read-only local actions listed above.
- [ ] Single/double/long assignment editor.
- [ ] Parameter validation and capability gating.
- [ ] User confirmation UX for destructive local data actions.
- [ ] Versioned persistence and backup/restore.
- [ ] Action execution history.

**Exit:** assignments survive restart, migration and backup/restore; unsupported actions are disabled with a reason.

### Phase 3 — Wi-Fi input and integrations
- [ ] MQTT event schema and topic namespace.
- [ ] TLS/authentication and per-device allowlist.
- [ ] MQTT input consumer and event deduplication.
- [ ] Outbound telemetry/events separated from inbound button events.
- [ ] Home Assistant discovery only after stable entity IDs/schema.
- [ ] Optional authenticated local webhook.
- [ ] Reconnect/offline/stale handling.

**Exit:** integration tests with a local broker, invalid credentials, replayed event, malformed payload and disconnect/reconnect.

### Phase 4 — automation product layer
- [ ] Extend existing rule model to multiple actions and typed triggers.
- [ ] Rule editor, templates and enable/disable.
- [ ] Persistent rules and execution history.
- [ ] Dry-run/replay UI.
- [ ] Scheduling, debounce, hysteresis, cooldown and quiet hours.
- [ ] Background execution using Android-appropriate lifecycle APIs.
- [ ] Verified signal-provider adapters only.

**Exit:** deterministic replay matches live evaluator; stale data never triggers; duplicate events do not repeat actions.

### Phase 5 — Tesla Fleet API (separate project module)
- [ ] OAuth app registration/configuration and consent.
- [ ] Secure token storage and revoke/disconnect.
- [ ] Virtual-key pairing/signing using official supported implementation.
- [ ] Read-only vehicle state provider first.
- [ ] Capability discovery and API region/permission checks.
- [ ] Command allowlist and per-action confirmation.
- [ ] State read-back and uncertain-outcome handling.
- [ ] Audit, tests and explicit user opt-in for each action.

**Exit:** no Tesla Fleet API command is available until official authorization/signing and capability checks pass. The independent WiCAN CAN path uses its own reviewed command-provider gate.

### Phase 6 — advanced S3XY-inspired automations
- [ ] Approach/geofence and reverse triggers only from verified data sources.
- [ ] Charging and battery preconditioning workflows.
- [ ] Context-aware dashboard/lighting integrations where supported.
- [ ] Device-specific haptic/knob/strip extensions through separate providers.
- [ ] Cross-vehicle profiles without Tesla-specific assumptions.

**Exit:** every trigger and action has provider, capability, provenance and safety metadata.

## 7. Required test matrix

- Gesture: short, double, long, boundary timing, bounce, hold, simultaneous inputs.
- Device: unknown device, revoked device, reconnect, low battery, duplicate event, malformed packet.
- Network: no broker, TLS failure, invalid credentials, stale event, event replay, flood/rate-limit, Wi-Fi change.
- Automation: missing signal, stale/future timestamp, hysteresis, cooldown, rule migration, dry-run/live parity.
- Persistence: process death, app upgrade, corrupted database, interrupted write, backup/restore, secret redaction.
- CAN safety: raw SLCAN transmit rejected; no arbitrary CAN frame path; simulator confirms RX-only capture behavior.
- Tesla API: no token, insufficient scope, vehicle asleep/offline, unsigned command, command timeout, duplicate retry, revoked key, state mismatch. Use mocks/sandbox; never test risky commands on a moving vehicle.

## 8. Definition of done

A feature is not complete because a screen or button appears. It is complete only when:
- implementation, tests and docs agree;
- device/provider and vehicle capability are explicitly identified;
- verification state and provenance are visible;
- no stale or guessed signal can trigger an action;
- all actions have an auditable result;
- secrets are protected;
- raw CAN TX is denied by default and only reviewed command providers can transmit, enforced by code and tests;
- Tesla commands are isolated behind official authorization/signing and user consent.

## 9. Source references

Repository references:
- `docs/AUTOMATION_AND_SEXY_BUTTON.md`
- `docs/AUTOMATION_ENGINE.md`
- `docs/S3XY_6_8_2_REFERENCE.md`
- `docs/S3XY_6_8_2_ACTIONS.md`
- `docs/COMPETITOR_APP_FEATURE_AUDIT.md`
- `docs/APK_REFERENCE_FEATURE_MATRIX.md`
- `docs/WICAN_CAPABILITY_MATRIX.md`
- `docs/IMPLEMENTATION_TASKS.md`
- `android/core/src/main/java/com/autodiag/core/automation/`

Official Tesla references:
- https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-commands
- https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-endpoints
- https://developer.tesla.com/docs/fleet-api/authentication/overview
- https://developer.tesla.com/docs/fleet-api/announcements

**Audit limitation:** this is a static repository/code-search review of the default branch and selected source files. No Android build, hardware BLE pairing, MQTT broker integration or real-vehicle test was run as part of this audit. No implementation code was changed by this plan commit.


---

# Addendum — controlled CAN TX, broader Tesla functions and reprogrammable low-cost buttons

**Decision recorded:** 2026-12-20. The previous blanket prohibition of CAN TX is superseded. The project may transmit CAN control traffic, but only through a strict command-provider boundary. Passive capture, read-only diagnostics and vehicle-control TX remain distinct paths.

## A. What the research establishes

### Tesla Model Y 2023 physical CAN access

Tesla service document CD-20-17-001 (revision R3/R4) documents a third-party CAN interface at connector X181 / SAE J1962:
- pins 6 and 14 are CAN-H/CAN-L;
- documented interface speed is 500 kbit/s;
- pins 4/5 are ground and pin 16 is accessory low-voltage power;
- Model Y vehicles built from start of production are included in applicability, subject to exact VIN/configuration and document revision.

This establishes a third-party CAN interface, not Tesla endorsement of aftermarket control. Tesla warns that third-party wiring/accessories are unsupported and may affect vehicle behavior, serviceability and warranty. Start with a reversible OBD/X181 adapter; verify the exact pinout and bus on the user's car before connecting TX.

Primary references:
- Tesla Service Bulletin CD-20-17-001 R3: https://service.tesla.com/docs/ServiceBulletins/External/CD/CD-20-17-001_Model_3Y_Third-Party_CAN_Bus_Interface_R3.pdf
- Tesla service document R4: https://service.tesla.com/docs/ServiceBulletins/External/CD/CD-20-17-001_Model_3Y_Third-Party_CAN_Bus_Interface_R4.pdf
- Tesla Model Y electrical references: https://service.tesla.com/docs/ModelY/ElectricalReference/

**WiCAN PRO compatibility is not yet proven.** Its public datasheet lists ESP32-S3, multiple CAN buses, Wi-Fi, BLE and USB-C used for firmware flashing (not operating power). Exact CAN channel exposed on the user's OBD adapter, firmware TX support, bus mapping, transceiver configuration, termination and wake/sleep behavior must be checked against actual hardware/firmware. Do not assume every advertised bus is available through OBD.
Reference: https://docs.meatpi.com/wican-pro/hardware/datasheet/

### CAN databases and command evidence

Candidate evidence sources, in order:
1. Tesla official service wiring diagrams and connector references for exact Model Y generation/build.
2. Versioned DBC datasets such as https://github.com/talas9/tesla-can-signal-db (model, firmware, bus and ECU scoped). A DBC is a signal-decoding source, not automatically a transmit-command specification.
3. Public, reproducible research and source code for exact vehicle generation, including documented message semantics and safety conditions.
4. Controlled passive captures from the user's own vehicle, comparing known user-initiated actions while stationary, recording exact software version, bus, timestamp and test notes.
5. Bench/simulator replay only for validating parser/transport framing. Never replay unknown vehicle traffic onto the live car.

For every candidate command, record provenance, source version, vehicle build/firmware applicability, bus, bitrate, message ID, payload layout, counter/checksum behavior if applicable, preconditions, expected state transition, timeout, stop behavior and confidence. Unknown or partially decoded fields block transmission. A DBC entry alone does not establish that a frame is safe or sufficient to actuate a feature.

**Do not guess a rear-liftgate close frame.** Determine whether the close request is represented on the third-party bus for the exact 2023 vehicle and whether it requires a counter, checksum, state machine, gateway authorization or additional messages. If evidence is incomplete, use the official Fleet API or physical close switch rather than synthesizing a frame.

### S3XY Buttons / Commander findings

Public S3XY material documents short, double and long press assignments, multiple programmable actions, wireless buttons communicating with a Commander over Bluetooth, and a Commander connected to the vehicle through a dedicated harness/OBD interface. Advertised function counts vary by product generation and marketing page.

Sources:
- https://www.enhauto.com/pages/buttons
- https://enhance.shoptico.com/commander
- https://enhance.shoptico.com/
- https://github.com/niklaswa/S3XYCommander (third-party BLE client; useful to understand public Commander BLE data surface, not proof of proprietary button protocol).

The Commander may combine CAN data with Tesla API data; not every advertised action is necessarily a CAN message. Our catalogue must tag each action by provider: CAN, official Fleet API, local Android action, MQTT/Home Assistant or external accessory.

## B. Additional useful action candidates

Build an evidence-backed catalogue, not a promise that every function is available on every Model Y firmware.

| Function family | Candidate actions | Initial provider/evidence |
|---|---|---|
| Liftgate/frunk | open, close, stop where supported | Official Tesla API first; CAN only after verified mapping |
| Locks/access | lock, unlock, walk-away/approach status | Fleet API / verified vehicle state |
| Charging | charge port open/close, start/stop charging, charge limit | Fleet API first; verified state telemetry |
| Climate | HVAC, temperature, defrost, preconditioning, Camp/Dog modes | Fleet API and capability checks |
| Windows | vent/close, only if official endpoint/capability supports it | Fleet API; never assume CAN |
| Mirrors/lights | fold/unfold, lights flash, cabin lighting | Verify per vehicle and provider |
| Convenience | glovebox, media, seat/steering-wheel heat, drive mode | Identify whether local CAN, vehicle API or MCU UI route is actually used |
| Diagnostics | snapshot, capture start/stop, health report, event bookmark | Local application actions; no vehicle TX |
| Home automation | publish predefined HA/MQTT event, garage/light scene | Authenticated MQTT/HA provider |
| Driver assistance | Autopilot, steering, braking, acceleration, lane changes | Excluded |

Each action carries provider, exact capability, vehicle applicability, safety class, confirmation, required state, timeout, read-back and audit policy.

## C. Revised CAN TX architecture

CAN RX/passive capture -> signal decoder/state store.
Read-only OBD requests -> read-only diagnostic provider.
Button/automation event -> typed Action Registry -> one of local actions, MQTT/HA, Tesla Fleet API provider, or Verified CAN Command Provider.

The Verified CAN Command Provider alone may access the TX-capable driver. A command policy gate checks exact vehicle/build, approved command template, preconditions, rate limit/cooldown, one-shot execution, read-back, cancellation and audit.

The low-level transport must not expose a generic send-arbitrary-frame API to UI or automation engine. A semantic action ID resolves to a reviewed, versioned command template. Default-deny applies to all other TX.

Mandatory guardrails:
- no raw CAN console or user-entered hex payloads in normal app;
- no arbitrary macro language that emits frames;
- no replay of captured vehicle frames as commands;
- per-command vehicle/build/bus allowlist;
- precondition check immediately before send;
- short-lived authorization and idempotency key;
- hard message-rate and burst limits;
- cancellation, timeout and read-back;
- uncertain result is not blindly retried;
- separate hardware TX enable and diagnostics mode;
- complete audit trail without credentials or sensitive raw payloads.

## D. Rear-liftgate delayed-close scenario

Target flow:
1. Vehicle provider confirms rear liftgate OPEN and vehicle PARK.
2. Paired rear button sends DOUBLE_PRESS.
3. App starts configurable 5 / 10 / 15 second countdown.
4. Another press, cancel control or loss of required state cancels it.
5. Immediately before execution, re-check liftgate state, vehicle state, device link, provider health and safety interlocks.
6. Send exactly one verified close request through an approved provider.
7. Read back liftgate state and report success, rejection or uncertain outcome.

Tesla owner's manual says to close using the underside switch, touchscreen or key fob and warns users to check the area and actively monitor movement. Obstruction detection is not a substitute for supervision. For the first implementation, countdown should end in hold-to-confirm close or explicit confirmation with a clear warning. Unattended close remains disabled until a safety review and exact supported command path prove it acceptable.
Manual: https://www.tesla.com/ownersmanual/modely/en_eu/GUID-3667D28B-5B3B-49CE-A1C1-3D70AC60D9F6.html

## E. Low-cost reprogrammable physical button hardware

Do not make the button store or transmit raw CAN commands. It stores a signed, versioned semantic action assignment (or only a button identity/gesture), then sends a compact event to AutoDiag. The app/Commander resolves the event to an approved action. This allows changing assignments without reflashing and prevents a cheap button from becoming a raw vehicle-bus transmitter.

**Profile 1 — BLE HID, simplest compatibility**
- Small BLE HID keyboard/media remote.
- Emits configurable HID keycodes; Android maps them to app actions.
- Standard Android input path, but many cheap remotes cannot be reprogrammed over USB/BLE. HID keycodes alone are not secure device identity; app-side allowlist is required.

**Profile 2 — DIY/open-firmware BLE button (recommended)**
- Nordic nRF52840-based board with physical buttons, battery management and USB-C; for example Seeed XIAO nRF52840 or compatible low-power board.
- USB-C exposes documented configuration/update mode for PC; BLE GATT exposes secure configuration for mobile.
- Device stores device ID, key material, profile version and semantic action/gesture mapping.
- BLE events use authenticated device identity, monotonic event counter/nonce and schema version.
- Requires firmware, enclosure, battery-life and OTA/USB update work. USB-C connector alone does not guarantee data/configuration capability.

**Profile 3 — Wi-Fi button**
- ESP32-S3/C3 class board with USB-C and Wi-Fi, configured over USB serial or authenticated local web UI.
- Suitable for mains/USB-powered buttons or a rear-mounted device with reliable power.
- Not first choice for coin-cell battery buttons due to higher Wi-Fi power draw.
- Events use authenticated MQTT over TLS with per-device credentials, event IDs and replay/staleness checks.

### Shared PC/mobile configuration UX

One versioned profile format:
- choose device;
- assign short/double/long gestures;
- choose typed action;
- configure parameters (for example 5/10/15 second delay);
- show provider, capability and safety requirements;
- validate and preview;
- transfer via USB-C or secure BLE GATT;
- verify read-back/hash and retain prior profile for rollback.

Never accept a free-form vehicle command string. User strings may be used only for labels or constrained MQTT templates under a strict schema.

Candidate references:
- https://www.seeedstudio.com/XIAO-BLE-Sense-nRF52840-p-5201.html
- https://www.nordicsemi.com/Products/nRF52840
- https://www.espressif.com/en/products/socs/esp32-s3
- https://docs.meatpi.com/wican-pro/hardware/datasheet/

Cheap marketplace remotes must be assessed by exact model/chipset and actual firmware configurability. Generic 433 MHz RF remotes, eWeLink remotes or unmodifiable BLE shutter buttons are not equivalent to programmable BLE HID/GATT devices.

## F. Revised implementation order

1. Reconcile duplicate automation engines and establish build baseline.
2. Add command-provider interfaces and deny-by-default CAN TX policy with simulator tests; do not enable real vehicle commands yet.
3. Inventory actual WiCAN PRO hardware revision, firmware, CAN channel mapping and TX support.
4. Import candidate Tesla Model Y 2023 DBC/signal data with provenance and compare to exact vehicle firmware/bus.
5. Build a command evidence register. Start with non-actuating state requests; then assess convenience actions. Rear-liftgate close remains blocked pending exact evidence and safety approval.
6. Implement semantic button events and profile provisioning over BLE GATT/USB-C, with BLE HID optional.
7. Implement action catalogue and rule engine; connect first verified command only after bench, simulator and static safety tests.
8. Add Fleet API as separate provider and compare supported operations; prefer official API where reliable and documented.

**Research status:** Tesla's public connector/bus interface and broad S3XY feature model are evidenced. A safe, exact rear-liftgate CAN TX frame for this exact 2023 Model Y/software has not been established. No real-vehicle CAN TX, button firmware, APK or hardware validation was performed in this addendum.


## G. Confirmed hardware target: WiCAN PRO (not generic WiCAN)

The user's adapter is **WiCAN PRO**. Use its own hardware and firmware documentation, not the original ESP32-C3 WiCAN OBD/USB assumptions.

Verified from the official MeatPi documentation:
- ESP32-S3, 16 MB flash, 8 MB PSRAM; dedicated OBD interpreter chip.
- Three CAN buses plus single-wire CAN, plus legacy OBD protocols.
- Wi-Fi 2.4 GHz and Bluetooth 5 LE.
- USB-C is for firmware flashing and is **not** the operating power source; WiCAN PRO is powered from the vehicle OBD socket (pin 16, 7–18 V).
- Separate USB host port is for accessories; do not confuse it with USB-C device/firmware connection.
- OBD pin map: 6/14 high-speed CAN, 3/11 medium-speed CAN, 12/13 third CAN, pin 1 single-wire CAN.
- Firmware documentation currently distinguishes stable 4.52 (legacy manual) and 6.x beta (new manual). The installed firmware version must be read from the user's device before writing integration code; do not assume v6 API/routes exist on 4.x.
- Firmware 6 documentation describes raw CAN connections over TCP, UDP, WebSocket, BLE and USB serial routes depending on configured bridge. It documents SLCAN and GVRET protocols.
- Firmware 6 CAN Monitor has a transmit list and explicit Normal mode for sending; Listen-only is for passive observation. This proves that the documented product/firmware has a CAN transmit path, but it does not prove that the correct vehicle bus is selected or that any proposed vehicle-control frame is valid.
- Firmware 6's J2534 PassThru is powerful and forwards diagnostic/reflash traffic. It is not to be exposed as the app's normal action path. Keep J2534 disabled unless a separate expert diagnostic workflow explicitly needs it.

Official sources:
- Datasheet: https://docs.meatpi.com/wican-pro/hardware/datasheet/
- Pinout: https://docs.meatpi.com/wican-pro/hardware/pinout/
- User manual / firmware-version distinction: https://docs.meatpi.com/wican-pro/
- Apps over Wi-Fi/BLE and connection routing: https://docs.meatpi.com/wican-pro/send-data/apps/
- CAN Monitor, Listen-only vs Normal, transmit list: https://docs.meatpi.com/wican-pro/tools/can-monitor/
- BLE API: https://docs.meatpi.com/wican-pro/connectivity/bluetooth/
- J2534 PassThru risk and enablement: https://docs.meatpi.com/wican-pro/send-data/j2534/

**Important implementation conclusion:** WiCAN PRO has the physical and firmware-level capability for CAN TX when configured in an appropriate mode. The AutoDiag app must still implement its own default-deny command policy. Never expose the device's generic CAN Monitor transmit editor, raw 'cansend', raw SLCAN TX, script 'can_tx', or unrestricted J2534 to the regular user action engine. All vehicle-control TX must pass through the typed Verified CAN Command Provider.

### WiCAN PRO integration checklist
1. Ask user to report exact hardware revision and installed firmware version (About/status screen).
2. Record current firmware version and whether it is stable 4.52 or 6.x beta. Do not silently upgrade firmware.
3. For initial vehicle capture, configure the exact CAN interface at 500 kbit/s and Listen-only; confirm X181 6/14 mapping and actual traffic.
4. Verify the app's transport path using simulator and controlled bench first. Firmware 6 supports SLCAN/GVRET and documented WebSocket/BLE/USB routes; choose the narrowest authenticated local route that the user's installed version supports.
5. Keep raw RX/capture, read-only OBD requests and approved vehicle-control TX as separate interfaces/capabilities.
6. Only after a separate review, enable the WiCAN CAN controller's Normal mode for the dedicated command provider. Do not leave arbitrary transmit UI enabled.
7. Monitor CAN error counters, bus-off, dropped frames, reconnects and unexpected traffic; stop TX on any anomaly.
8. The Tesla service bulletin's X181 connector is a third-party interface and Tesla disclaims support for non-Tesla accessories; use a reversible adapter and do not splice factory wiring.



## H. Handoff prompt for a second AI

A separate self-contained implementation brief has been added:
- `docs/AI_HANDOFF_SMART_BUTTONS_WICAN_PRO.md`

It contains the confirmed WiCAN PRO hardware/firmware facts, Tesla X181 sources, CAN evidence workflow, per-action provider-selection policy (Fleet API vs verified CAN vs local vs MQTT), programmable BLE/USB-C button design, liftgate example, security boundaries, phased implementation and required deliverables for the next AI.
