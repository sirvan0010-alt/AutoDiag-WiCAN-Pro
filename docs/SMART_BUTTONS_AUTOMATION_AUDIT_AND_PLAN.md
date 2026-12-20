# Smart Buttons & Automation — repository audit and implementation plan

**Audit date:** 2026-12-20  
**Audited base:** `main` (repository default branch)  
**Planning branch:** `feature/smart-buttons-dual-transport-plan`  
**Scope:** S3XY Buttons 6.8.2 reference extraction, current Android automation core, WiCAN transport, external physical buttons over BLE and Wi-Fi, MQTT/Home Assistant, Tesla Fleet API separation.

## 1. Executive conclusion

AutoDiag already contains a useful deterministic, read-only automation foundation. The main missing work is not another evaluator: it is the product/runtime layer connecting physical button events, persistent user-defined actions, automation rules, live verified signals, Android lifecycle and external integrations.

The repository already documents a Sexy Button-style layer in `docs/AUTOMATION_AND_SEXY_BUTTON.md`. This plan is an implementation-oriented audit addendum, not a replacement for that architecture.

**Non-negotiable boundaries**

1. WiCAN raw CAN remains RX-only. No arbitrary CAN frame injection, no guessed CAN IDs and no CAN-based vehicle control.
2. Read-only diagnostic requests (for example standard OBD requests needed to obtain a response) must remain distinguishable from raw CAN transmission. They must not be used as a back door for actuator, coding, reset, routine-control or other state-changing services.
3. Tesla remote actions, if implemented, belong only to a separate official Tesla Fleet API provider with OAuth authorization and Tesla Vehicle Command Protocol / virtual-key signing as required. They must never be routed through WiCAN CAN.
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

The application has TCP transport paths for ELM327 and SLCAN/raw CAN plus simulator and capture/monitor foundations. The generic transport exposes a send method, so the RX-only safety boundary must be enforced above and below the raw CAN path, not assumed from naming or UI.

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
                 WiCAN RX-only diagnostics                       MQTT / Home Assistant
                 verified signal providers                       notifications / history

            Separate, optional boundary — never connected to CAN TX:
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
- RX-only raw CAN monitoring and capture.
- Only explicitly permitted read-only diagnostic request paths may transmit diagnostic requests; they must not be confused with raw CAN frame injection.
- No arbitrary CAN writes, actuator control, coding, reset, flashing, security access or guessed identifiers.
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
- [ ] Write an explicit RX-only raw CAN policy and identify every raw SLCAN send path.
- [ ] Add tests proving raw CAN TX is rejected by the application path.
- [ ] Keep read-only OBD request transport separately typed and allowlisted.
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

**Exit:** no Tesla command is available until official authorization/signing and capability checks pass. WiCAN CAN path remains unchanged and RX-only.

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
- raw CAN RX-only is enforced by code and tests;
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
