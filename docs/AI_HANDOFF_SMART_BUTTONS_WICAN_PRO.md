# AI Handoff — Smart Buttons, Automation and controlled Tesla CAN/API actions

**Purpose:** This document is a self-contained implementation brief for a coding/research AI continuing work in `sirvan0010-alt/AutoDiag-WiCAN-Pro`. Read it together with `docs/SMART_BUTTONS_AUTOMATION_AUDIT_AND_PLAN.md` and the existing architecture/reference documents listed below.

**User's confirmed hardware and decisions**
- Vehicle: Tesla Model Y Performance, model year 2023.
- Adapter: **WiCAN PRO** (not original WiCAN OBD, WiCAN USB or a generic ELM327).
- User explicitly changed the former blanket CAN RX-only decision: **controlled CAN TX is now in scope**.
- Both physical programmable buttons and automation rules are required.
- Button connectivity: Bluetooth and Wi-Fi.
- User wants low-cost ready-made or DIY physical buttons configurable from Android phone or PC, preferably over Bluetooth or USB-C. Reassignment should not require firmware reflashing.
- User's example: rear liftgate open; double-press a physical button near the rear; configurable 5/10/15 second countdown; then close the liftgate if the vehicle/provider supports a safe and verified implementation.
- This is a research + implementation project, not permission to guess unknown CAN frames or test risky commands on a live car.

## 1. Mission

Build an evidence-based, S3XY Buttons-inspired programmable button and automation system. It must support:
1. External physical button input (BLE HID, documented BLE GATT and Wi-Fi/MQTT).
2. A shared, versioned button profile configurable from Android and desktop/PC.
3. Short, double, long and later hold gestures.
4. Typed action catalogue with parameters, capabilities, safety metadata and provider selection.
5. Multi-step automation rules, timers, cancellation, conditions, event history and replay.
6. Vehicle actions through either a **verified local CAN provider** using WiCAN PRO or an **official Tesla Fleet API provider**.
7. Local diagnostic actions and Home Assistant/MQTT actions.
8. Explicit provenance for every signal and every vehicle command.

Do not copy proprietary S3XY code, UI assets, firmware, or private protocol. Learn from public feature descriptions and independently implement interoperable generic concepts.

## 2. First task: inspect repository before changing code

Repository: https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro

Read at minimum:
- `docs/SMART_BUTTONS_AUTOMATION_AUDIT_AND_PLAN.md`
- `docs/AUTOMATION_AND_SEXY_BUTTON.md`
- `docs/AUTOMATION_ENGINE.md`
- `docs/S3XY_6_8_2_REFERENCE.md`
- `docs/S3XY_6_8_2_ACTIONS.md`
- `docs/COMPETITOR_APP_FEATURE_AUDIT.md`
- `docs/WICAN_CAPABILITY_MATRIX.md`
- `docs/IMPLEMENTATION_TASKS.md`
- `diagnostic-data/references/s3xy_buttons_6_8_2.json`
- `android/core/src/main/java/com/autodiag/core/automation/`
- `core/src/main/kotlin/com/autodiag/wican/core/transport/`

Reconcile the two existing automation implementations before extending either:
- `src/main/kotlin/com/autodiag/wican/core/automation/AutomationEngine.kt`
- `android/core/src/main/java/com/autodiag/core/automation/`

Identify Gradle inclusion, runtime callers, tests and module dependencies. Choose one authoritative engine; do not create a third. Establish build/test/lint baseline before changing code. Report exact commands and results. Do not claim tests/builds that were not run.

## 3. WiCAN PRO: exact hardware and firmware facts

The target adapter is **WiCAN PRO**. Use MeatPi's WiCAN PRO documentation, not the original WiCAN assumptions.

Official references:
- Datasheet: https://docs.meatpi.com/wican-pro/hardware/datasheet/
- Pinout: https://docs.meatpi.com/wican-pro/hardware/pinout/
- User manual and firmware distinction: https://docs.meatpi.com/wican-pro/
- Apps over Wi-Fi/BLE: https://docs.meatpi.com/wican-pro/send-data/apps/
- CAN Monitor: https://docs.meatpi.com/wican-pro/tools/can-monitor/
- BLE: https://docs.meatpi.com/wican-pro/connectivity/bluetooth/
- J2534: https://docs.meatpi.com/wican-pro/send-data/j2534/
- Firmware source: https://github.com/meatpiHQ/wican-fw

Documented device properties:
- ESP32-S3, 16 MB flash, 8 MB PSRAM, dedicated OBD interpreter.
- Three CAN buses and single-wire CAN, in addition to legacy OBD protocols.
- Wi-Fi 2.4 GHz and Bluetooth 5 LE.
- USB-C is for firmware flashing; it is **not** the device's operating power input.
- WiCAN PRO runs from the OBD socket, pin 16 (7–18 V).
- The separate USB host port is for accessories; do not confuse it with USB-C.
- OBD pins: 6/14 high-speed CAN, 3/11 medium-speed CAN, 12/13 third CAN, pin 1 single-wire CAN.
- Firmware documentation distinguishes stable 4.52 (legacy manual) and 6.x beta (new manual). The installed version is unknown until read from the user's unit. Do not silently update firmware or write v6-only integration before detecting version.

Firmware 6 documentation explicitly describes:
- CAN raw-frame connections via configured TCP/UDP/WebSocket/BLE/USB routes, with SLCAN/GVRET/RealDash/binary formats.
- CAN Monitor's transmit list and the distinction between Listen-only and Normal mode.
- J2534 PassThru can forward diagnostic and reflash traffic; it is a powerful expert feature, not the app's normal action mechanism.
- BLE exposes documented HTTP/API routes through its transport.
- Firmware 6 CAN Monitor has manual raw frame transmit. This is a low-level tool and must never be exposed as the regular user's action engine.

**Important:** this establishes WiCAN PRO hardware/firmware CAN TX capability in documented modes, not the validity of any Tesla control frame. Before implementing transport code, inspect actual firmware version, hardware revision, active bus channel, pin mapping, bitrate, and the precise supported API/protocol. Firmware 4.x and 6.x are not interchangeable.

### Required WiCAN PRO integration behavior
- Begin with passive Listen-only capture on the documented Tesla X181 bus at 500 kbit/s.
- Confirm the installed WiCAN PRO firmware and the correct bus channel before interpreting captures.
- Test the app transport using a simulator/bench setup before connecting a TX-capable client to the vehicle.
- Keep passive CAN capture, read-only OBD requests and state-changing CAN command capability as three distinct interfaces.
- Default-deny all TX except typed command objects issued by the reviewed CAN command provider.
- Never expose arbitrary hex frames, raw SLCAN send, `cansend`, firmware script `can_tx`, or unrestricted J2534 to button assignments/automation.
- Do not silently switch Listen-only to Normal. TX activation must be explicit, visible, and gated.
- Monitor bus-off, error counters, frame loss, unexpected traffic, connection loss and device restarts; abort TX on anomalies.
- Do not assume every WiCAN PRO CAN channel is physically routed to Tesla X181 pins 6/14. Verify the pin/bus mapping on actual hardware and firmware.

## 4. Tesla vehicle CAN source and evidence strategy

Primary Tesla service document:
- Tesla Model 3/Y Third-Party CAN Bus Interface CD-20-17-001 R3: https://service.tesla.com/docs/ServiceBulletins/External/CD/CD-20-17-001_Model_3Y_Third-Party_CAN_Bus_Interface_R3.pdf
- Newer R5: https://service.tesla.com/docs/ServiceBulletins/External/CD/CD-20-17-001_Model_3Y_Third-Party_CAN_Bus_Interface_R5.pdf

The Tesla bulletin documents connector X181, SAE J1962:
- pins 6 and 14: high-speed CAN, 500 kbit/s;
- pins 4/5: ground;
- pin 16: accessory low-voltage supply;
- Model Y VIN applicability includes 5YJ from 2021-01-13, LRW from 2020-12-14, and 7SA/XP7 from start of production in R3. Check current bulletin revision and the actual VIN prefix/build for exact applicability.
- Tesla states non-Tesla/third-party electrical accessories are unsupported and installed at the user's risk. Prefer a reversible adapter; do not splice factory wiring.

Potential signal/DBC research:
- https://github.com/talas9/tesla-can-signal-db — candidate versioned Tesla CAN signal database. Inspect its actual model/year/firmware coverage and license. A DBC is primarily a decoding definition; it is **not automatically a transmit-command specification**.
- Official Tesla service electrical references: https://service.tesla.com/docs/ModelY/ElectricalReference/
- Public reproducible reverse-engineering projects may be used only with source/version/provenance and exact vehicle applicability documented.
- Passive captures from the user's own vehicle can help compare known user actions while stationary. Capture exact vehicle firmware, bus, bitrate, timestamps and controlled test procedure. Never replay unknown captures to the live vehicle.
- Bench/simulator replay may validate parsers/transport only. Never replay unknown traffic to a live vehicle.

For each candidate command, create an evidence record:
- semantic action ID and human-readable action;
- exact vehicle model/year/build/VIN prefix scope;
- vehicle software version and relevant ECU/firmware;
- source URL, repository commit/tag, license and extraction date;
- physical bus/channel, bitrate and CAN ID type/width;
- arbitration ID, DLC and payload layout only where proven;
- counter/checksum/authentication behavior, if any;
- preconditions, state machine, timing and inter-message requirements;
- expected state transition and independent read-back signal;
- abort conditions, timeout, retry policy and idempotency;
- test evidence: static source, simulator, bench, then controlled vehicle validation;
- confidence/status: UNKNOWN, OBSERVED, DECODED, BENCH_VERIFIED, VEHICLE_VERIFIED, APPROVED_FOR_TX.

No message may become transmit-capable merely because it appears in a DBC or passive capture. Unknown payload fields, rolling counters, checksums, authentication, gateway state or required companion messages block TX. Never guess message IDs or payloads.

## 5. Per-action provider selection: CAN vs Tesla Fleet API vs local vs MQTT

Implement a provider-neutral Action Registry. Each action can have one or more providers, but the selected provider must be explicit and visible.

### Decision policy

1. **Official Tesla Fleet API first** when the exact action is documented, the required OAuth scopes and virtual-key signing are available, and latency/vehicle wake behavior is acceptable. Prefer the official, authenticated API over reverse-engineered CAN for remote actions.
2. **Verified WiCAN PRO CAN provider** only when a specific command and its state feedback are proven for the exact Model Y generation/build/software and bus, with documented preconditions and safety review. Do not choose CAN simply because the hardware can transmit.
3. **Local Android action** for app-only functions such as capture, diagnostics, reports, dashboards, logs and notifications.
4. **MQTT/Home Assistant** for home automation and external integrations. Keep inbound button events separate from outbound automation events.
5. If no provider is verified, show **NOT_SUPPORTED / NOT_VERIFIED** with reason. Never silently fall back from API to CAN or vice versa.

### Official Tesla Fleet API sources
- Vehicle Commands: https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-commands
- Vehicle endpoints: https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-endpoints
- OAuth/scopes: https://developer.tesla.com/docs/fleet-api/authentication/overview
- Tesla Vehicle Command SDK: https://github.com/teslamotors/vehicle-command

Official docs list, among others, a trunk actuation endpoint for front/rear trunk, charge start/stop and charge limit, climate keeper modes (Off/Keep/Dog/Camp), window vent/close with location constraints, HomeLink trigger, and other vehicle commands. The exact current endpoint, scope, capability and response semantics must be checked at implementation time. The vehicle requires the app's virtual key enrolled for signed vehicle commands; unsigned commands are rejected. Do not store Tesla password. Use OAuth and secure token storage/revocation. Use Tesla's official Vehicle Command Protocol/SDK or supported proxy rather than inventing signing.

Fleet API also exposes vehicle state endpoints. Check freshness/timestamps; cached vehicle data may be stale and should not be used as an immediate precondition without age validation. Avoid unnecessary polling/wake-ups.

### Candidate action catalogue (not a promise of support)

| Function | Preferred first provider | CAN provider policy |
|---|---|---|
| Rear/frunk open/close | Fleet API documented trunk command if exact operation supported | Only after exact message + state feedback proven |
| Lock/unlock | Fleet API | CAN only if independently proven and justified |
| Charge start/stop/limit | Fleet API | Do not assume CAN |
| Charge-port door | Verify current Fleet API capability | CAN only after proof |
| Climate / temperature / defrost / preconditioning | Fleet API | No guessed CAN |
| Keep/Dog/Camp | Fleet API documented climate keeper mode | No guessed CAN |
| Windows vent/close | Fleet API if scope/vehicle constraints satisfied | No guessed CAN |
| HomeLink | Fleet API if equipped/authorized | No guessed CAN |
| Mirrors/lights | Investigate Fleet API and exact vehicle capabilities | CAN only after proof |
| Seats/steering-wheel heat | Investigate API capability first | CAN only after proof |
| Media | Use supported app/API/provider if available | Do not invent MCU CAN messages |
| Capture/snapshot/report/dashboard | Local Android | No vehicle-control TX |
| Garage/lights/home scenes | Authenticated MQTT/HA | No vehicle CAN |
| Autopilot/steering/braking/acceleration/lane changes | Excluded | Excluded |

Each catalogue entry must show provider, vehicle capability, source evidence, permissions, safety class, confirmation, required state, timeout, cancellation, read-back and audit policy.

## 6. Example: rear liftgate delayed close

Desired user flow:
1. Vehicle provider confirms rear liftgate OPEN and vehicle PARK using fresh state data.
2. Paired physical rear button sends DOUBLE_PRESS.
3. App starts a configurable 5/10/15 second countdown.
4. Another press, app cancel or loss of required state cancels the pending action.
5. Immediately before execution, re-check liftgate state, PARK state, device link, provider health and configured safety interlocks.
6. Send exactly one verified close request through the selected provider.
7. Read back the state and report success, rejection or uncertain outcome. Do not blindly retry an uncertain actuation.

Provider resolution:
- Check the current official Fleet API `actuate_trunk` semantics and test whether the API can close the rear liftgate on this exact Model Y/software. Official docs describe front/rear trunk actuation but this must be validated.
- Research CAN only if API path is unavailable or has a material limitation. Do not guess a CAN message from a DBC.
- If neither provider is verified, disable the action with an explanation.

Safety:
- Tesla owner's manual: https://www.tesla.com/ownersmanual/modely/en_eu/GUID-3667D28B-5B3B-49CE-A1C1-3D70AC60D9F6.html
- The manual warns to check surroundings and monitor liftgate movement; anti-pinch is not a substitute for supervision.
- Initial release should implement countdown ending in a hold-to-confirm/explicit confirmation rather than unattended closure. Unattended timer close stays disabled until safety review and exact supported command path prove it acceptable.
- Cancel immediately if state becomes stale, vehicle leaves Park, button/device disconnects, command provider is unhealthy or any required precondition fails.

## 7. Programmable low-cost physical buttons

The button is an **input device**, not a CAN controller. Never store raw CAN frames or arbitrary executable command strings in a button.

### Hardware profiles

A. BLE HID remote:
- Fastest compatibility route if Android receives standard HID keyboard/media events.
- Use only for basic gestures; enforce app-side device allowlist and test Android foreground/background behavior.
- Many cheap camera/shutter remotes are not user-programmable and may not expose secure identity. Do not assume USB-C or BLE means configurable.

B. DIY/open BLE GATT button (recommended reference design):
- Nordic nRF52840 class, for example Seeed XIAO nRF52840, buttons, battery management, USB-C data, optional status LED/haptic and enclosure.
- USB-C PC configuration/update mode and secure BLE GATT mobile configuration.
- Device stores stable identity, key material, profile schema/version and semantic action/gesture assignment only.
- Events carry device identity, schema version, monotonically increasing counter/nonce and event ID; authenticate and reject replay/stale events.
- Reassignment must not require firmware flashing. Firmware updates are a separate operation with rollback.
- Validate battery life, wake/sleep, debounce, enclosure/weather resistance and mounting before recommending a hardware SKU.

C. Wi-Fi button:
- ESP32-C3/S3 with USB serial config or authenticated local configuration UI.
- Suitable for USB/mains-powered locations; not preferred for coin-cell battery buttons.
- Use MQTT over TLS with per-device credentials, event IDs, topic allowlist, replay/staleness checks and rate limits.

### Shared profile format and UX
- One versioned schema shared by Android and PC configuration tool.
- Bind device -> button -> gesture -> typed semantic action -> validated parameters.
- Gestures: short, double, long; hold later.
- Parameters are typed (e.g. countdown seconds enum [5,10,15]); no free-form CAN payloads.
- Configure, validate, preview, transfer via USB-C or secure BLE GATT, read back and verify profile hash.
- Keep previous profile for rollback; log who/when changed it.
- A button can send a generic event ID and gesture; the app can resolve current action mapping, so remapping may not require changing device firmware.
- Support local simulator/test screen that displays gestures but does not execute actions.

## 8. Automation/action engine requirements

- One authoritative engine after module/caller audit.
- Typed event triggers as well as semantic numeric signals.
- Multiple ordered actions per rule, AND/OR conditions, state transitions, schedules and threshold edges.
- Timers, debounce, hysteresis, cooldown, quiet hours, rate limits, idempotency and cancellation.
- Per-signal quality/freshness checks. Reject missing, stale, future-dated or implausible data.
- Persist profiles/rules/history with versioned schema migrations, atomic writes, corruption detection and backup/restore. Never silently replace corrupted configuration with empty state.
- Secrets/tokens stored in Android secure storage, excluded from logs/export.
- Dry-run/replay must match live evaluator; audit every trigger, provider choice, confirmation, execution result and cancellation.
- Android background execution must respect modern Android permissions/lifecycle; no silent permanent background service assumption.

## 9. Security/safety policy for CAN TX

- Default deny.
- Only typed, versioned, reviewed command templates may be sent by Verified CAN Command Provider.
- UI/automation never receives a generic send-frame API.
- No arbitrary hex editor, raw macro, captured-frame replay, guessed ID, fuzzing or high-rate traffic on a live vehicle.
- Exact vehicle/build/software/bus applicability is mandatory.
- Fresh precondition check immediately before transmission.
- One-shot, bounded rate, timeout and idempotency; uncertain result is not automatically retried.
- Read-back after actuation; fail closed if feedback unavailable.
- Physical CAN TX disabled in diagnostic Listen-only mode; explicit operator-controlled mode transition.
- Stop on bus errors, unexpected frames, device disconnect, state mismatch or provider failure.
- Keep CAN provider isolated from Tesla Fleet API; never auto-fallback between them.
- No driver-assistance or vehicle-motion control: no Autopilot, steering, braking, acceleration, lane changes or similar actions.

## 10. Phased implementation / acceptance

**Phase 0 — repo and device inventory**
- Resolve duplicate engines and build baseline.
- Inspect WiCAN PRO firmware version and API docs; no device firmware upgrade without user consent.
- Identify all raw CAN send paths and isolate them behind a provider boundary.
- Add tests that reject unregistered TX.

**Phase 1 — button foundation**
- Typed ButtonDevice/Event/Gesture/Trust models.
- Simulator, BLE HID, then documented BLE GATT provider.
- Pairing/allowlist, event counter/replay protection, test UI.

**Phase 2 — action catalogue**
- Typed ActionDefinition/Parameter/Result/Provider/C capability metadata.
- Local safe actions first; no raw CAN.
- Assignment editor, persistent profile and history.

**Phase 3 — Wi-Fi/MQTT**
- Authenticated event schema, TLS, per-device credentials, allowlist, replay/dedupe/stale rejection.
- Inbound button events separate from outbound HA telemetry.
- Integration tests with local broker.

**Phase 4 — automation**
- Multi-action rules, typed triggers, timers, cancellation, editor, persistence, replay and audit.

**Phase 5 — Tesla Fleet API**
- OAuth scopes, secure token lifecycle, virtual-key provisioning and official signing implementation.
- Read-only state first, freshness checks, capability detection.
- Add allowlisted commands with explicit confirmation and read-back.

**Phase 6 — verified CAN TX**
- Only after WiCAN PRO firmware/channel is confirmed and candidate command evidence reaches required confidence.
- Bench/simulator, then controlled stationary vehicle test with abort plan and no people/obstructions near actuators.
- Do not make a CAN action available just because the transport can send.

**Phase 7 — advanced actions and ecosystem**
- Additional convenience features, Home Assistant discovery, device profiles, multi-vehicle support.

Acceptance means source evidence, implementation, tests, documentation and UI all agree. A screen/mock is not a completed function. No real-vehicle test may be claimed unless actually performed and logged.

## 11. Required output from the next AI

Before coding:
1. Report exact WiCAN PRO firmware and transport capabilities needed from user; ask only for missing device-specific information.
2. Produce an action-by-action provider matrix (Fleet API / verified CAN / local / MQTT / unsupported), with cited source and confidence.
3. Produce a CAN evidence register; clearly mark unknown command frames as unknown.
4. Produce a hardware shortlist with exact chipset, firmware/configurability, USB data support, BLE profile, battery/charging, estimated cost and source links. Do not recommend generic marketplace remotes without proof they can be reconfigured.
5. Propose implementation order with tests and acceptance criteria.

Then implement incrementally on a feature branch, run CI/build/tests, report commits and actual artifact paths. Do not claim real hardware/vehicle verification without performing it.

## 12. Sources index

- Tesla third-party CAN interface R3: https://service.tesla.com/docs/ServiceBulletins/External/CD/CD-20-17-001_Model_3Y_Third-Party_CAN_Bus_Interface_R3.pdf
- Tesla third-party CAN interface R5: https://service.tesla.com/docs/ServiceBulletins/External/CD/CD-20-17-001_Model_3Y_Third-Party_CAN_Bus_Interface_R5.pdf
- Tesla Model Y electrical references: https://service.tesla.com/docs/ModelY/ElectricalReference/
- Tesla CAN signal DB candidate: https://github.com/talas9/tesla-can-signal-db
- WiCAN PRO datasheet: https://docs.meatpi.com/wican-pro/hardware/datasheet/
- WiCAN PRO pinout: https://docs.meatpi.com/wican-pro/hardware/pinout/
- WiCAN PRO firmware/manual: https://docs.meatpi.com/wican-pro/
- WiCAN PRO CAN Monitor: https://docs.meatpi.com/wican-pro/tools/can-monitor/
- WiCAN PRO BLE: https://docs.meatpi.com/wican-pro/connectivity/bluetooth/
- WiCAN PRO J2534: https://docs.meatpi.com/wican-pro/send-data/j2534/
- WiCAN firmware: https://github.com/meatpiHQ/wican-fw
- Tesla Fleet API Vehicle Commands: https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-commands
- Tesla Fleet API vehicle endpoints: https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-endpoints
- Tesla Fleet API OAuth: https://developer.tesla.com/docs/fleet-api/authentication/overview
- Tesla Vehicle Command SDK: https://github.com/teslamotors/vehicle-command
- Tesla Model Y owner manual: https://www.tesla.com/ownersmanual/modely/en_eu/GUID-3667D28B-5B3B-49CE-A1C1-3D70AC60D9F6.html
- S3XY Buttons public product reference: https://www.enhauto.com/pages/buttons
- Third-party public Commander research: https://github.com/niklaswa/S3XYCommander

**Status at handoff:** documentation/research only. No verified rear-liftgate CAN frame is known for the user's exact 2023 Model Y software. No WiCAN PRO firmware version has yet been read from the user's physical unit. No CAN TX, BLE button firmware, APK or real-vehicle actuation has been validated by this handoff.
