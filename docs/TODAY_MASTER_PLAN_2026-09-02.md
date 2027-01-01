# AutoDiag-WiCAN-Pro — Master Plan & Decisions

**Date:** 2026-12-30  
**Status:** Single authoritative master plan / active implementation sequence  
**Purpose:** Maintain one complete, numbered source of truth for product requirements, architecture, implementation status, CI, safety, evidence and future work.

> **Jediný hlavní plán projektu.** Veškeré priority, implementační body, stav, rozhodnutí, CI, nápověda, CAN komunikace a audity jsou vedeny pouze zde. Ostatní technické dokumenty jsou specifikace nebo důkazní podklady, nikoli další plány.
>
> **Číslování:** hlavní oblast je 1.0, její body 1.1, 1.2 atd.; další hlavní oblast je 2.0. Čísla se nemění podle data ani větve.
>
> **Pracovní pravidlo:** dokončit celý související bod, změny spojit do jednoho commitu a teprve poté spustit CI. Neposílat commity po jednotlivých drobnostech. Bod není ověřený, dokud CI neprojde na přesném SHA.
>
> Dokument důsledně odděluje **fakta o protokolu**, **data konkrétního vozidla**, **diagnostickou interpretaci**, **opravárenská data**, **odhady** a **UI**. Nevymýšlet signály, CAN ID, limity, čísla dílů, postupy ani chování protokolu.

---

## 1.0 Product goal

Build an open, modular Android automotive diagnostics and automation platform around **WiCAN PRO**, usable across ICE, hybrid, PHEV and EV vehicles.

The application must be **READ-first** and evidence-driven:

- connect to WiCAN PRO reliably;
- automatically detect and expose available communication methods;
- discover the vehicle and its ECUs/modules;
- read generic OBD-II data where supported;
- read manufacturer-specific data through verified vehicle profiles;
- provide live data, graphs, dashboards and HUD;
- run diagnostic tests and monitor results, including non-continuous monitors / Mode 06 where available;
- collect DTCs from all reachable ECUs;
- explain DTCs with evidence and vehicle context;
- when reliable repair data exists, show parts, part numbers, labor time, price ranges and repair procedures for the exact vehicle scope;
- produce pre-purchase / automated diagnostic reports;
- support EV battery and high-voltage diagnostics with explicit safety and confidence handling;
- support telemetry, MQTT/Home Assistant and automation;
- keep any future WRITE/coding/service functions isolated, disabled by default and explicitly verified.

The architecture must work for **all supported cars**, not just Tesla. Tesla is the reference implementation because its public service documentation provides a useful model for linking diagnostics to service procedures.

---

## 2.0 Core architecture

The common vehicle model is:

```text
VehicleProfile
 ├─ vehicle
 ├─ ECU[]
 │   ├─ identification
 │   ├─ protocol
 │   ├─ addressing
 │   ├─ capabilities
 │   ├─ sensors[]
 │   ├─ monitors[]
 │   └─ dtcs[]
 ├─ liveData[]
 ├─ monitors[]
 ├─ dashboard[]
 ├─ communication[]
 └─ verification[]
```

Common data flow:

```text
UI
 ↓
Use cases / session orchestration
 ↓
Diagnostic analysis
 ↓
Vehicle profile decoders
 ↓
UDS / ISO-TP / OBD protocol layers
 ↓
CAN / ELM / SLCAN framing
 ↓
WiCAN transport
```

### 2.1 Architectural rule

Transport code must not contain Tesla, Škoda, VW, Hyundai, Kia, BMW, etc. business meaning.

Protocol layers must not contain UI behavior.

Vehicle profiles must not implement TCP framing.

Repair knowledge must not be hard-coded into a DTC parser.

---

## 3.0 Communication and WiCAN PRO

## 3.1 Automatic protocol detection

On connection the application should attempt verified detection of available methods and select the best supported method automatically.

Target protocol families:

- ISO 15765-4 CAN, 11-bit, 500 kbit/s;
- ISO 15765-4 CAN, 29-bit, 500 kbit/s;
- CAN 11-bit, 250 kbit/s;
- CAN 29-bit, 250 kbit/s;
- KWP2000 / ISO 9141 K-Line where hardware and vehicle support it;
- raw CAN / SLCAN where appropriate.

AUTO mode must never claim a protocol as supported merely because a probe timed out or because a profile says it should exist. Detection must produce evidence.

## 3.2 Manual selection

The user must be able to override AUTO and select a protocol manually.

The UI should show:

- selected protocol;
- detected protocols;
- unavailable/failed protocols;
- bitrate;
- CAN identifier mode;
- connection state;
- latency;
- effective sampling rate;
- frames/s where meaningful;
- RX/TX counts;
- errors/timeouts/dropped frames where measurable.

## 3.3 WiCAN transport

Support the transport capabilities relevant to WiCAN PRO, including as applicable:

- Wi-Fi TCP;
- WebSocket endpoints where verified by firmware/API;
- UDP broadcast/unicast for live-data paths where verified;
- BLE where supported by the hardware/firmware;
- ELM327 TCP endpoint (commonly port 3333);
- SLCAN/raw CAN paths (commonly port 23 in existing WiCAN usage).

Firmware/API endpoints discussed and requiring verification against the actual firmware before being treated as stable:

- `/ws_client.js`
- `/autopid_data`
- `/littlefs/auto_pid.json`
- `car_data.json`
- `/store_config`
- `/store_auto_data`
- `/check_status`

The documented firmware reference discussed was **v4.51p_beta-01**. Firmware/API compatibility must be versioned rather than assumed.

## 3.4 Session lifecycle

Implement explicit events/states such as:

- `SESSION_STARTED`
- `TRANSPORT_CONNECTED`
- `ELM_INITIALIZED`
- `CAPABILITY_DISCOVERED`
- `VEHICLE_IDENTIFIED`
- `ECU_DISCOVERED`
- `MEASUREMENT_RECEIVED`
- `DTC_RECEIVED`
- `TEST_PHASE_STARTED`
- `TEST_PHASE_COMPLETED`
- `LOAD_STARTED`
- `LOAD_STOPPED`
- `RECOVERY_STARTED`
- `BUS_HEALTH_CHANGED`
- `CAPTURE_STARTED`
- `CAPTURE_STOPPED`
- `ANALYSIS_COMPLETED`
- `SESSION_ENDED`

This Diagnostic Event Stream becomes the common backbone for UI, logging, replay, reports and automation.

---

## 4.0 Communication performance and adaptive sampling

The application must measure communication instead of pretending that the requested sampling rate is always achieved.

Track where possible:

- command latency;
- response latency;
- round-trip time;
- actual samples/s;
- frames/s;
- RX/TX throughput;
- timeout rate;
- dropped/invalid frame count;
- queue/backpressure;
- bus load when raw CAN statistics permit it.

## 4.1 Sampling modes

User-selectable target rates:

- 10 Hz;
- 20 Hz;
- 50 Hz;
- MAX / hardware-limited;
- AUTO/adaptive.

The Live Data Engine should adapt based on:

- number of selected PIDs/signals;
- protocol round-trip time;
- ECU response rate;
- transport latency;
- bus load;
- dropped frames/timeouts;
- WiCAN hardware limitations.

Where possible, group compatible PID requests instead of issuing unnecessary sequential commands.

Hardware CAN filtering should be used when supported, including ESP32-S3/TWAI filtering where applicable.

---

## 5.0 ELM327 / OBD-II protocol foundation

Implement typed protocol responses rather than passing raw strings directly to UI.

Required foundations:

- command/response normalization;
- prompt (`>`) framing;
- buffering of fragmented TCP chunks;
- timeout/error classification;
- adapter capability discovery;
- protocol selection;
- multi-ECU addressing;
- ISO-TP segmentation/reassembly;
- negative response handling;
- traceable raw response storage.

Existing Mode 01 support must be evolved into a registry-driven decoder system rather than a small hard-coded PID list.

## 5.1 Generic OBD-II target coverage

### 5.2 Mode 01 — current data

Build a PID registry supporting, as evidence permits:

- engine RPM;
- vehicle speed;
- coolant temperature;
- engine load;
- intake air temperature;
- MAP;
- MAF;
- throttle/pedal position;
- ignition timing;
- control module voltage where available;
- fuel-related values;
- emissions-related values;
- supported-PID bitmaps;
- vehicle-specific extensions.

Existing implementation currently includes a small set such as RPM, speed, coolant temperature and MAP; do not treat this as complete.

### 5.3 Mode 02 — freeze frame

Parse and associate freeze-frame PIDs with the DTC/event that caused the frame where available.

### 5.4 Mode 03 — stored DTCs

Implement protocol-level parsing first, then pass normalized DTC objects to the knowledge layer.

### 5.5 Mode 04 — clear DTCs

Keep clearing explicitly separated from read-only diagnostics. It must require deliberate user action and clear safety/confirmation semantics.

### 5.6 Mode 05 — oxygen sensor monitoring

Support where the vehicle/ECU exposes standard Mode 05 data.

### 5.7 Mode 06 — on-board monitoring

This is critical for non-continuous monitors such as the previously discussed EGR example.

Store at least:

- OBDMID;
- TID;
- CID;
- current/test value;
- minimum;
- maximum;
- scaling;
- unit;
- pass/fail/within-limit state;
- raw response;
- ECU/source;
- verification/provenance.

Example discussed: Škoda Fabia EGR monitor with current approximately 2.222%, minimum -35%, maximum 11.899%, reported OK. This is an example of the data shape, not a universal EGR limit.

**Important:** Mode 06 limits are monitor/ECU/vehicle specific. Never generalize one vehicle's limits to all vehicles.

### 5.8 Mode 07 / Mode 0A

Support pending and permanent DTCs where exposed.

### 5.9 Mode 09

Support identification data such as:

- VIN;
- calibration IDs;
- calibration verification numbers;
- other standardized identifiers as supported.

### 5.10 Multi-ECU

The architecture must permit multiple ECUs to answer the same standardized request and must preserve ECU identity/source for every response.

---

## 6.0 ECU discovery / full vehicle scan

The application should be able to discover as many reachable modules as the vehicle/protocol permits, for example:

- engine / powertrain;
- transmission;
- ABS/ESC;
- SRS/airbag;
- 4WD/AWD;
- BCM/body;
- instrument cluster;
- climate/HVAC;
- BMS/HV battery;
- charging controller;
- gateway;
- steering;
- ADAS/camera/radar modules;
- other manufacturer-specific ECUs.

For each discovered ECU preserve:

- human name;
- ECU address / functional address where known;
- protocol;
- request/response addressing;
- VIN relation;
- software identification;
- hardware identification;
- calibration information;
- supported services;
- supported measurements;
- supported DTC services;
- diagnostic session capabilities;
- evidence of discovery;
- verification state.

Hard-coded address mappings may exist only as **illustrative/profile data** and must never be presented as universal.

---

## 7.0 Vehicle identity and capability model

Create a vehicle-scoped identity model containing, where known:

- VIN;
- manufacturer;
- model;
- generation;
- model year;
- production date/range;
- engine/motor;
- battery variant;
- transmission;
- drivetrain;
- region/market;
- ECU identities;
- ECU software/hardware versions;
- protocol configuration.

Capabilities must be cached by vehicle/ECU scope with provenance and revision information.

A signal should be considered exact only when the vehicle/ECU/profile scope supports it.

---

## 8.0 Live Data Engine

The user must be able to select **1–16 live values** simultaneously.

The UI must support:

- stacked time-series graphs;
- synchronized timestamps;
- rolling history buffer;
- pause/freeze view;
- min/max/current/statistics;
- landscape phone layout;
- readable units;
- quality/availability indicators;
- calculated-vs-measured distinction;
- raw-source inspection;
- adaptive sampling information.

HTML5 Canvas/WebGL was discussed as a possible rendering direction for high-frequency graphs, but implementation should follow the Android UI architecture already present in the repository.

---

## 9.0 Standard ICE live data

Where the vehicle supports the measurement, target:

- RPM;
- speed;
- engine load;
- coolant temperature;
- intake air temperature;
- throttle position;
- accelerator pedal position;
- MAP/boost;
- MAF;
- ignition timing;
- fuel pressure/rail pressure where available;
- lambda/O2 values where available;
- control module voltage;
- ambient/other temperature values;
- vehicle-specific sensors.

The app must distinguish:

- measured;
- calculated;
- inferred;
- unavailable;
- unknown;
- unverified.

---

## 10.0 EV / hybrid live data

Use the same architecture, but expose EV-specific measurements when supported:

- HV pack voltage;
- HV pack current;
- HV pack power;
- SoC;
- SoH;
- battery temperature min/max/average;
- cell voltage min/max;
- cell voltage delta;
- cell temperature delta;
- charge/discharge state;
- charging power/state;
- motor RPM;
- motor torque where actually available;
- inverter/motor temperatures;
- isolation resistance/status;
- 12 V battery voltage/status;
- thermal-management state;
- drive-unit data;
- vehicle-specific BMS values.

Never invent a Tesla signal/CAN ID or universal EV threshold.

---

## 11.0 EV battery health analysis

Battery health must be an orchestration layer over measured evidence, not a single guessed SoH number.

Target analysis phases:

- `STATIC`
- `LOAD`
- `RECOVERY`
- `TREND`
- `CONFIDENCE`

The analysis should include, where data exists:

- cell spread at rest;
- cell spread under load;
- recovery behavior;
- temperature influence;
- SoC influence;
- charging behavior;
- discharge behavior;
- pack voltage/current/power;
- capacity-related evidence;
- isolation status;
- drive-unit state;
- repeated fingerprints over time.

A low cell voltage under load must be interpreted in context; it is not automatically a failed cell/module.

Status-only isolation information must never be converted into a fabricated resistance value such as mΩ.

---

## 12.0 Dashboard

Create configurable dashboard widgets/gauges for values such as:

- RPM;
- speed;
- boost/MAP;
- power;
- torque;
- SoC;
- pack voltage/current/power;
- temperatures;
- battery delta;
- selected diagnostics.

Dashboard configuration must be profile/data driven rather than vehicle logic embedded in composables.

---

## 13.0 HUD / mirrored display

Provide a HUD mode intended for windshield reflection.

Requirements:

- horizontally mirrored output;
- large high-contrast values;
- minimal distractions;
- configurable widgets;
- live update;
- landscape-friendly layout;
- warning state that is understandable without reading small text.

The HUD uses the same Live Data / Dashboard data source as the normal UI.

---

## 14.0 Diagnostic Event Stream and evidence model

Every important diagnostic fact should be traceable to evidence.

Measurements should preserve at least:

- value;
- unit;
- timestamp;
- source;
- ECU;
- vehicle scope;
- raw representation;
- quality;
- availability;
- verification;
- measured/calculated/inferred flag.

Verification states:

- `UNKNOWN`
- `UNVERIFIED`
- `PARTIALLY_VERIFIED`
- `VERIFIED`

Availability states:

- `AVAILABLE`
- `PARTIAL`
- `UNAVAILABLE`
- `UNKNOWN`
- `ERROR`

This prevents an unsupported or missing feature from silently becoming PASS/FAIL.

---

## 15.0 Raw CAN tools

Implement a proper raw CAN layer and UI tools for:

- frame parsing;
- CAN 11-bit/29-bit handling;
- bitrate;
- filters;
- frame counters;
- RX/TX statistics;
- bus load where measurable;
- error frames/status where available;
- dropped-frame counters;
- capture;
- replay;
- indexed replay sessions.

**Replay safety:** replay must never implicitly transmit to a live vehicle. A replay session is analysis/simulation by default.

---

## 16.0 Capture / replay / simulator

All new decoders should be testable without a real vehicle.

Provide:

- deterministic simulator inputs;
- recorded CAN/ELM traces;
- replay indexes;
- parser tests;
- protocol tests;
- vehicle-profile tests;
- regression fixtures.

The simulator/replay path is the first validation layer before real-vehicle testing.

---

## 17.0 DTC architecture

The DTC pipeline must be:

```text
ECU / protocol response
 ↓
DTC parser
 ↓
Normalized DTC
 ↓
Vehicle/ECU context
 ↓
Knowledge lookup
 ↓
Diagnostic interpretation
 ↓
Repair intelligence
 ↓
Estimate / procedure / report
```

A DTC must **not** directly equal a failed component.

The app should show:

- code;
- ECU;
- protocol/source;
- textual meaning where verified;
- severity;
- symptoms;
- possible causes;
- diagnostic checks;
- evidence;
- related components;
- related tests;
- repair references;
- confidence/verification.

A component/part shortcut is allowed only when a source explicitly supports it or repeated validated evidence justifies a carefully qualified association.

---

## 18.0 Repair intelligence — DTC to mechanic-ready information

This is a major product requirement.

When a DTC is shown and reliable data exists, the app should immediately build a **Repair Intelligence Card** for the exact vehicle scope.

Target content:

1. DTC and ECU
2. What it means
3. Severity / drivability / safety relevance
4. Possible causes
5. Diagnostic checks
6. Required parts
7. OEM/manufacturer part numbers
8. Superseded/replacement part numbers
9. Quantity
10. New/reuse/discard requirements
11. Labor time
12. Labor cost
13. Parts cost
14. Total estimated range
15. Tools
16. Mechanical repair procedure
17. Electrical repair / wiring guidance
18. Calibration/programming requirements
19. Safety prerequisites
20. Post-repair checks
21. DTC clear / verification step where appropriate
22. Direct source links
23. Source provenance
24. Data age/revision
25. Confidence/verification status

The estimate must be a range when exact price or labor information is not available.

Never present an invented exact price, part number, labor time or procedure.

---

## 19.0 Exact vehicle matching for repair data

Repair knowledge must be matched against:

- VIN where possible;
- manufacturer;
- model;
- generation;
- model year;
- production date;
- engine/motor;
- battery variant;
- transmission;
- drivetrain;
- region;
- ECU;
- ECU software/hardware;
- protocol/diagnostic context.

If exact matching cannot be proven, the UI must say that the information is approximate or broader-scope rather than exact.

---

## 20.0 Repair source hierarchy

Preferred evidence order:

1. Official OEM service manual / technical documentation
2. Official OEM service portal
3. Licensed professional repair database
4. OEM TSB / recall / service campaign
5. Reputable professional repair database
6. Verified community data
7. General web/video/forum material

Source records must contain:

- provider;
- source type;
- vehicle scope;
- access level;
- URL/reference;
- revision/date where known;
- verification state;
- license/access notes.

Copyright rule: do not copy large proprietary/OEM manuals into the repository. Store metadata, references, permitted summaries and direct links; integrate licensed data where legally available.

---

## 21.0 Tesla reference source

The Tesla public Model Y DIY documentation supplied during the session is an important public reference:

`https://service.tesla.com/docs/Public/diy/modely/cs_cz/`

It explicitly warns that procedures/parts may vary by configuration/region and that the exact vehicle and applicable procedure must be verified. It also contains DIY areas covering general procedures, power/restart, wheels/tires/brakes, wipers, doors/windows, filters, cameras/windows, frunk/trunk, accessories, towing, low-voltage battery and charging.

Use it as a **public source link and source metadata**, not as a reason to copy the manual contents wholesale.

Other Tesla service references discussed:

- Tesla Service Manual
- Tesla Service Mode / Service Mode Plus
- Tesla public DIY documentation
- Tesla service procedure correction codes / labor information where publicly exposed

For high-voltage procedures, the application must preserve the source's qualification/safety requirements and must not turn dangerous HV work into casual home instructions.

---

## 22.0 Labor and price estimation

The application needs a transparent estimate engine.

## 22.1 Labor classes

Support:

- OEM flat-rate / warranty time;
- published professional standard time;
- independent estimate;
- user-configured estimate.

User settings should include:

- currency;
- country/region;
- workshop hourly rate;
- dealer vs independent shop;
- VAT/tax treatment;
- markup;
- preferred parts source.

## 22.2 Parts data

Each part record should preserve:

- component;
- OEM/manufacturer number;
- supersession;
- quantity;
- mandatory/optional;
- new/reuse/discard;
- source;
- region/currency;
- date/currency of price;
- price type;
- availability/link;
- confidence.

## 22.3 Total estimate

```text
parts subtotal
+ labor time × selected labor rate
+ optional shop charges
+ applicable taxes/markup
= transparent total estimate
```

If only a range is available, show a range and explain its origin.

---

## 23.0 Professional repair data integrations

Professional data providers were discussed as possible integration targets, not as data that may simply be copied into the open-source repository.

Examples:

- ALLDATA Repair / ALLDATA Labour Times;
- Mitchell 1 ProDemand / Estimate Guide;
- other licensed OEM/professional databases.

The architecture should support a `RepairSourceResolver` so providers can be added without changing DTC parsers or UI.

Provider access must be explicit: public, licensed, authenticated, unavailable, or link-out-only.

---

## 24.0 Repair procedure model

Create a structured `RepairProcedure` model containing:

- vehicle scope;
- DTC/ECU/component scope;
- procedure type;
- source;
- access;
- revision/date;
- labor time;
- correction code where applicable;
- tools;
- parts;
- safety warnings;
- prerequisites;
- steps/summary;
- torque information where legally/source-permitted;
- wiring information where legally/source-permitted;
- calibration/programming;
- post-repair checks;
- verification state.

Procedure types should distinguish at least:

- inspection;
- mechanical repair;
- electrical diagnosis;
- wiring repair;
- replacement;
- calibration;
- programming;
- adaptation;
- HV/EV procedure;
- post-repair verification.

---

## 25.0 Two repair UI modes

Discussed product concept:

### 25.1 "Jsem doma"

For a skilled DIY user:

- required tools;
- required parts;
- part numbers;
- mechanical/electrical procedure summary;
- safety prerequisites;
- difficulty;
- estimated time;
- estimated parts/labor cost;
- post-repair checks;
- direct source link.

### 25.2 "Jsem v servisu"

For professional use:

- full ECU/DTC context;
- diagnostic evidence;
- repair procedure reference;
- labor operation/correction code;
- parts list;
- wiring/diagnostic references;
- calibration/programming requirements;
- report/export.

The app must not lower safety requirements in DIY mode.

---

## 26.0 Pre-purchase / automatic diagnostic workflow

Implement a state machine for automated testing.

Suggested phases:

```text
CONNECT
 ↓
IDENTIFY VEHICLE
 ↓
DISCOVER ECUs
 ↓
READ DTCs
 ↓
READ FREEZE FRAME
 ↓
READ READINESS
 ↓
READ LIVE DATA
 ↓
RUN AVAILABLE MONITORS
 ↓
EV/BATTERY TESTS IF SUPPORTED
 ↓
ANALYZE
 ↓
BUILD REPAIR ESTIMATES
 ↓
GENERATE REPORT
```

Unsupported steps must remain `UNAVAILABLE`/`UNKNOWN`; they must not become PASS.

---

## 27.0 Report model

Reports should preserve:

- vehicle identity;
- session timestamp;
- WiCAN/adapter identity;
- communication metrics;
- discovered ECUs;
- DTCs;
- freeze-frame data;
- readiness;
- Mode 06 results;
- live-data snapshots;
- EV battery health analysis;
- evidence/provenance;
- repair intelligence;
- parts;
- labor;
- cost estimates;
- confidence/verification;
- warnings;
- unsupported areas.

Reports should be useful for a private owner, buyer, technician and service discussion without pretending to be an OEM certificate.

---

## 28.0 Knowledge Base runtime

The current `DtcKnowledge` concept should evolve into a general knowledge runtime containing:

- DTC definitions;
- symptoms;
- possible causes;
- diagnostic tests;
- repair references;
- vehicle scope;
- ECU scope;
- sources;
- verification;
- revision/date;
- provider/license metadata.

Add a source resolver and evidence ranking system.

Knowledge lookup must be deterministic and testable.

---

## 29.0 Vehicle profiles

Vehicle profiles are the scalable mechanism for manufacturer-specific information.

A profile may contain:

- vehicle matching criteria;
- ECU list;
- request/response IDs;
- diagnostic protocol;
- PID/signal definitions;
- units/scaling;
- cell/temperature/HV definitions;
- capabilities;
- source/provenance;
- verification state;
- revision.

External WiCAN profile/reverse-engineering projects discussed during the session may be used as research inputs, but their values must be independently verified before being promoted to `VERIFIED`.

---

## 30.0 Manufacturer expansion

After generic OBD + Tesla/EV foundations, expand through profiles/protocol layers to:

- VAG: VW / Audi / Škoda / SEAT / CUPRA;
- Hyundai / Kia;
- BMW;
- Mercedes-Benz;
- Renault / Dacia;
- Nissan;
- Mitsubishi;
- Toyota;
- Ford;
- GM;
- Stellantis brands;
- Volvo / Polestar;
- additional manufacturers as evidence becomes available.

Protocol foundations should include, as required by the vehicle:

- UDS;
- ISO-TP;
- KWP2000;
- K-Line;
- manufacturer-specific diagnostic services.

---

## 31.0 UDS / service framework

Future read-oriented UDS foundations should support, where verified:

- Diagnostic Session Control `0x10`;
- Security Access `0x27` only in a controlled framework;
- Read Data By Identifier `0x22`;
- Write Data By Identifier `0x2E` only in the future isolated WRITE layer;
- Routine Control `0x31` only when explicitly supported and safely isolated.

All WRITE/coding/adaptation/service-actuation functionality is:

- separate from read-only code;
- disabled by default;
- explicitly gated;
- vehicle/profile scoped;
- evidence verified;
- confirmation required;
- never triggered automatically by a DTC.

---

## 32.0 Automation / MQTT / Home Assistant

Extend the same diagnostic event and measurement model to:

- MQTT;
- Home Assistant;
- remote telemetry;
- parked/driving notifications;
- threshold alerts;
- charge-cost calculations;
- vampire-drain monitoring;
- geofencing;
- sampling calibration;
- automated reports.

Automation must operate on typed events/measurements, not UI strings.

---

## 33.0 UI information quality

Every important value should expose a compact information/tooltip mechanism.

Tooltip metadata should be schema-driven and may include:

- definition;
- unit;
- source;
- calculation;
- normal context;
- verification;
- limitations;
- vehicle scope.

The UI must make it visually obvious when a value is:

- measured;
- calculated;
- inferred;
- unavailable;
- unverified;
- verified.

---

## 34.0 Safety rules — non-negotiable

1. Read-only is the default.
2. Never invent CAN IDs, signals, PID scaling, thresholds or repair procedures.
3. Never convert unknown status into a numerical measurement.
4. Never claim an unsupported test passed.
5. Never present a DTC as proof that one exact component failed unless evidence supports it.
6. Never infer universal battery-health limits from one vehicle.
7. Never infer resistance from a status-only isolation result.
8. Never automatically transmit replay traffic to a live vehicle.
9. Never automatically clear DTCs.
10. Never automatically perform actuator tests/coding/programming.
11. Keep HV procedures visibly safety-gated.
12. Preserve source/provenance for diagnostic and repair claims.
13. Preserve exact vehicle/ECU scope.
14. Preserve uncertainty instead of hiding it.
15. Licensed/proprietary repair information must not be copied into the open repository without permission.

---

## 35.0 Implementation sequence

This is the agreed progression. Work incrementally; each stage should compile and have tests before the next major layer is added.

## 35.1 P0 — Architecture and evidence foundation

- [ ] Vehicle identity/scope model
- [ ] ECU identity/capability model
- [ ] typed measurement model
- [ ] verification/availability states
- [ ] Diagnostic Event Stream
- [ ] source/provenance model
- [ ] repository architecture cleanup
- [ ] update stale AI handoff/context docs

## 35.2 P1 — WiCAN communication foundation

- [ ] transport abstraction
- [ ] TCP/ELM framing robustness
- [ ] raw CAN/SLCAN transport
- [ ] reconnect lifecycle
- [ ] protocol detection
- [ ] communication metrics
- [ ] trace/logging
- [ ] capability discovery
- [ ] simulator/replay fixtures

## 35.3 P2 — Protocol stack

- [ ] typed ELM responses
- [ ] OBD-II normalizer
- [ ] ISO-TP
- [ ] negative responses
- [ ] multi-ECU support
- [ ] CAN frame parser/filter/stats

## 35.4 P3 — Generic OBD

- [ ] registry-driven Mode 01
- [ ] supported-PID discovery
- [ ] live-data scheduler
- [ ] Mode 02 freeze frame
- [ ] Mode 03 DTC
- [ ] Mode 04 clear, gated
- [ ] Mode 05
- [ ] Mode 06 monitors
- [ ] Mode 07 pending DTC
- [ ] Mode 09 VIN/CALID/CVN
- [ ] Mode 0A permanent DTC
- [ ] readiness

## 35.5 P4 — ECU discovery

- [ ] functional scan
- [ ] physical ECU discovery
- [ ] ECU identification
- [ ] software/hardware IDs
- [ ] capability persistence
- [ ] multi-ECU DTC aggregation

## 35.6 P5 — Live Data + UI

- [ ] 1–16 selectable values
- [ ] rolling graphs
- [ ] landscape layout
- [ ] dashboard gauges
- [ ] mirrored HUD
- [ ] sampling controls
- [ ] communication quality display

## 35.7 P6 — Tesla READ profile

- [ ] exact vehicle/profile matching
- [ ] verified signal catalog
- [ ] Tesla diagnostic decoding
- [ ] EV measurements
- [ ] service/DIY source metadata

## 35.8 P7 — EV health

- [ ] STATIC/LOAD/RECOVERY/TREND/CONFIDENCE
- [ ] cell spread context
- [ ] battery fingerprint
- [ ] charging analysis
- [ ] thermal analysis
- [ ] isolation-status analysis
- [ ] drive-unit analysis
- [ ] EV report

## 35.9 P8 — Repair intelligence

- [ ] RepairSource
- [ ] RepairProcedure
- [ ] RepairPart
- [ ] LaborEstimate
- [ ] PriceEstimate
- [ ] RepairEstimateEngine
- [ ] DTC → repair references
- [ ] exact vehicle matching
- [ ] source resolver
- [ ] DIY/service UI modes
- [ ] transparent estimates
- [ ] source links/provenance

## 35.10 P9 — Pre-purchase automation/reporting

- [ ] test state machine
- [ ] evidence aggregation
- [ ] report model
- [ ] PASS/FAIL only where supported
- [ ] repair-cost summary

## 35.11 P10 — Knowledge/provider layer

- [ ] OEM source registry
- [ ] licensed provider adapters
- [ ] ALLDATA/Mitchell-style integration boundary
- [ ] offline/cache behavior
- [ ] revision/update handling

## 35.12 P11 — Remote/automation

- [ ] MQTT
- [ ] Home Assistant
- [ ] telemetry
- [ ] alerts
- [ ] geofence
- [ ] charge-cost / vampire drain

## 35.13 P12 — Additional vehicle families

- [ ] VAG
- [ ] Hyundai/Kia
- [ ] BMW
- [ ] Mercedes
- [ ] Renault/Dacia
- [ ] Nissan/Mitsubishi
- [ ] Toyota/Ford/GM/Stellantis/Volvo/Polestar

## 35.14 P13 — Isolated WRITE framework

- [ ] UDS service framework
- [ ] explicit capability gates
- [ ] safety review
- [ ] confirmation UX
- [ ] dry-run/simulator first
- [ ] no arbitrary write implementation

---

## 36.0 Concrete code components to implement

The next code pass should introduce or evolve components with responsibilities similar to:

```text
core/
 ├─ vehicle/
 │   ├─ VehicleIdentity
 │   ├─ VehicleScope
 │   ├─ EcuIdentity
 │   └─ CapabilitySnapshot
 │
 ├─ diagnostics/
 │   ├─ DiagnosticEvent
 │   ├─ Measurement
 │   ├─ Dtc
 │   ├─ DtcKnowledge
 │   ├─ DiagnosticEvidence
 │   ├─ RepairIntelligence
 │   ├─ RepairProcedure
 │   ├─ RepairPart
 │   ├─ LaborEstimate
 │   ├─ PriceEstimate
 │   ├─ RepairEstimate
 │   ├─ RepairSource
 │   ├─ RepairSourceResolver
 │   └─ RepairEstimateEngine
 │
 ├─ obd/
 │   ├─ ObdPidDefinition
 │   ├─ ObdPidRegistry
 │   ├─ Mode01Decoder
 │   ├─ Mode02Decoder
 │   ├─ Mode03Decoder
 │   ├─ Mode05Decoder
 │   ├─ Mode06Decoder
 │   ├─ Mode07Decoder
 │   ├─ Mode09Decoder
 │   └─ Mode0ADecoder
 │
 ├─ protocol/
 │   ├─ IsoTp
 │   ├─ Uds
 │   ├─ Kwp
 │   └─ NegativeResponse
 │
 ├─ transport/
 │   ├─ WiCanTransport
 │   ├─ Elm327Transport
 │   ├─ SlcanTransport
 │   └─ CommunicationMetrics
 │
 ├─ live/
 │   ├─ LiveDataEngine
 │   ├─ SamplingController
 │   └─ RollingSeriesBuffer
 │
 ├─ capture/
 │   ├─ CanCapture
 │   └─ ReplayEngine
 │
 └─ profiles/
     ├─ VehicleProfile
     ├─ ProfileResolver
     └─ Tesla / VAG / HyundaiKia / ...
```

Exact package paths may differ from this sketch; responsibilities are the important part.

---

## 37.0 Required tests

At minimum, create automated tests for:

### 37.1 Transport

- fragmented TCP response;
- prompt handling;
- timeout;
- reconnect;
- malformed response;
- metrics.

### 37.2 OBD

- Mode 01 known PIDs;
- supported-PID bitmap;
- Mode 03 DTC;
- Mode 06 scaling/min/max/current;
- Mode 09 VIN;
- multi-ECU response handling.

### 37.3 ISO-TP/UDS

- single-frame;
- first/consecutive frames;
- flow control;
- multi-frame reassembly;
- negative response parsing.

### 37.4 Vehicle profile

- exact match;
- partial match;
- no match;
- wrong production range;
- wrong ECU software;
- verification state propagation.

### 37.5 Repair intelligence

- DTC without repair mapping;
- DTC with possible causes but no confirmed part;
- exact part match;
- superseded part;
- labor + parts range;
- source provenance;
- stale/unknown price;
- unsupported procedure;
- exact vs approximate vehicle scope.

### 37.6 Safety

- unsupported step never becomes PASS;
- replay never transmits by default;
- write operation cannot execute from a read-only diagnostic event;
- HV procedure retains safety gating.

---

## 38.0 Definition of done for each feature

A feature is not considered complete merely because a decoder exists.

It is complete when:

1. data model exists;
2. protocol layer exists;
3. source/provenance exists;
4. simulator/replay fixture exists;
5. automated tests exist;
6. UI state handles unavailable/error/unknown;
7. verification level is explicit;
8. real-vehicle validation status is documented;
9. documentation/roadmap is updated;
10. safety constraints are enforced.

---

## 39.0 Existing repository work to preserve

The repository already contains the following important foundations that should be evolved rather than discarded:

- WiCAN/ELM connectivity work;
- `CapabilitySnapshot`;
- `ReplayIndex`;
- `DtcKnowledge`;
- `PrePurchaseReport`;
- `DiagnosticTooltips`;
- `Mode01Decoder`;
- simulator/replay concepts;
- the single master plan and REFERENCES documentation;
- existing repair-knowledge architecture document.

Any stale document that claims Mode 01 is completely absent must be corrected to reflect the actual implementation. Separate implementation backlogs and roadmaps are not maintained; their requirements are consolidated into this file.

---

## 40.0 Final product principle

The application should behave like a diagnostic platform, not a collection of hard-coded screens:

```text
WiCAN
  ↓
Transport
  ↓
Protocol
  ↓
ECU discovery
  ↓
Vehicle profile
  ↓
Typed measurements / DTCs / tests
  ↓
Evidence + verification
  ↓
Knowledge
  ↓
Repair intelligence
  ↓
Cost + parts + labor
  ↓
Procedure / report / automation
```

The same pipeline must support ICE, hybrid, PHEV and EV vehicles.

**Most important rule:** when the app does not know something, it must say that it does not know it. Verified data should be clearly stronger than inferred data, and exact vehicle scope should always beat generic assumptions.


---

---

## 41.0 CAN Learning & Automation

**Priority:** P0 / highest active implementation stream. Target hardware is WiCAN PRO; the initial reference vehicle is Tesla Model Y Performance 2023. No undocumented vehicle-specific CAN IDs, bit meanings, units or commands are assumed.

**Authoritative product boundary (2026-12-31): CAN Learning is passive; executing the functions created from that learning is not.** The learning/capture path observes CAN RX and never transmits. The finished product must also support controlled, authorized CAN TX through the separate Verified CAN Command Provider defined in section 42.0. A blanket RX-only restriction on the whole application or on all automation is incorrect. Read-only diagnostics remain a separate path. No captured raw frame is automatically replayed or promoted into an executable command.

### 41.1 Product goal and learning workflow

1. Connect WiCAN PRO through a firmware-verified passive CAN RX path for learning and capture. This RX-only constraint applies to observation, not to the separate execution path.
2. Start a bounded capture and record capture quality, transport, firmware, bitrate and timestamps.
3. Record an operator marker immediately before and after a manually performed vehicle action.
4. Build non-overlapping baseline, event and post-event settling windows.
5. Compare the windows and show candidate CAN IDs, changed payload bytes/bits, cadence, counters and capture quality.
6. Repeat the same experiment and run negative/control trials.
7. Save a candidate only with raw-capture hash, experiment markers, vehicle/firmware/transport scope, algorithm version and exact evidence references.
8. Promote a candidate only after repeatability, independent evidence and explicit semantic verification.
9. Use verified semantic events as automation triggers; never treat a correlated raw frame as a command.

### 41.2 CL-001 to CL-010 delivery sequence

- **CL-001 — passive capture lifecycle:** start/pause/resume/stop, monotonic timestamps plus wall-clock anchor, bounded buffering, loss/overrun accounting, disconnect/reconnect handling and reuse of autodiag-can-capture-v1.
- **CL-002 — event markers and experiment timeline:** timestamped action-start/action-complete/note markers, repeated trials, non-overlapping baseline/event/post windows and pause/resume integration.
- **CL-003 — differential analysis:** integrate CanMiningDiff, CanFrameView and CanCaptureMiningAdapter; compare IDs, DLC, bytes/bits, cadence and bursts; handle malformed, sparse, unsorted and incomplete captures.
- **CL-004 — candidate classification/confidence: SOFTWARE VERIFIED** on exact code SHA `c4dc21fc660141bea7678077a0d68988ea316801`; Android Core CI, CodeQL, diagnostic database validation and on-demand project health audit all passed. Physical WiCAN PRO validation remains open.
- **CL-005 — event library/provenance: SOFTWARE VERIFIED** on exact code SHA `cc2f5dbf669bc2a92c7c803ac602950948644fc6`; Android Core CI `53140219777`, CodeQL `53140219673`, diagnostic database validation `53140219665` and on-demand project health audit `53140219658` all passed. Software verification only; physical WiCAN PRO validation and durable storage/UI integration remain open.
- **CL-006 — automation builder: SOFTWARE VERIFIED.** Implementation code SHA `080a8d0926b14d91fe971798548b870da5579690`; focused workflow-selector fix SHA `33340abf8803a7437535aa59183126a9a9ae4414`. Android Core CI run `53153651885` attempt 2 passed, including Core unit tests, Android debug build, simulator compile/tests, Kotlin lint, workflow lint and final aggregate gate. CodeQL `53153651925`, diagnostic database validation `53153651981` and project health audit `53153652089` passed. The first app-build attempt failed only because Maven Central returned HTTP 429; retry of that failed job passed. Added configurable continuous-satisfaction debounce, backward-compatible JSON/schema, cancellation audit outcome and bounded in-memory audit history. Existing cooldown, edge suppression, stale-data gates and strict `WRITE_COMMAND` block remain intact. This is still a read-only notification/evaluation runtime; it does not dispatch vehicle commands.
- **CL-007 — BLE proximity: SOFTWARE VERIFIED** on exact code/workflow SHA `0d0d0a8eac89338fb9fc4898b6aa9d79a22a6eab`. Android Core CI `53156298454`, CodeQL `53156298415`, diagnostic database validation `53156298465` and on-demand project health audit `53156298785` all passed. Focused permission/state-machine tests, Kotlin lint, Android debug build, simulator compilation/tests and aggregate gate passed. Added API-specific scan permission policy, explicit background execution gate, RSSI hysteresis, enter/exit dwell, lost-signal timeout, timestamp-regression fail-closed behavior, explicit user opt-in and an independent secondary condition. This is a platform-neutral policy/state machine, not a physical BLE scanner; device scanning, OS background lifecycle and hardware validation remain open.
- **CL-008 — authenticated action providers: FOUNDATION SOFTWARE VERIFIED** on exact code/workflow SHA `002e28a92daa5057a3e0b2f7d7d746c5737ff126`. Android Core CI `53163529404`, CodeQL `53163529441`, diagnostic database validation `53163529403` and on-demand project health audit `53163529392` all passed. Core unit tests, simulator compile/tests, Android app debug build, Kotlin/Gradle lint, workflow lint, Czech documentation validation and aggregate Android CI gate passed. Added a fail-closed semantic action dispatcher with action/vehicle/build allowlisting, provider-kind separation (Tesla Fleet API vs Verified CAN), explicit opt-in and expiring confirmation, fresh precondition re-check, per-action cooldown, one-shot idempotency, bounded timeout, no blind retry after uncertainty, provider-receipt validation and audit events. The dispatcher accepts semantic action metadata only, never raw CAN IDs/frames/payloads. Actual authenticated Tesla Fleet API integration, reviewed per-action provider implementations, durable authorization/idempotency and hardware-backed Verified CAN provider remain unimplemented; no live vehicle action is enabled.
- **CL-009 — WiCAN PRO transport integration and physical validation: SOFTWARE BENCH FOUNDATION VERIFIED** on exact code SHA `fe7ebdf06c39820270cc389ebea448d95a50538d`. Android Core CI `53167013118`, CodeQL `53167013261`, diagnostic database validation `53167013221` and on-demand project health audit `53167013191` all passed. Core tests include `TcpSlcanTxCommandChannelTest` and `SlcanTxSessionTest`; simulator compilation/tests, Android debug build, Kotlin lint and workflow lint passed. Added a dedicated TCP SLCAN command channel with strict command allowlisting, one-byte CR acknowledgement validation, bounded timeout, fail-closed socket teardown and no retry on uncertain outcomes. Local TCP loopback tests are software-only. Physical WiCAN PRO hardware/firmware identification, configured SLCAN endpoint, bus/channel/bitrate and RX/TX bench verification remain open; no physical or vehicle test is claimed.
- **CL-010 — Czech-first UI and end-to-end acceptance:** capture quality, experiment timeline, evidence inspection, confidence explanation, event library and safe activation flow.

### 41.3 CAN-mining analysis milestones

- **M1 — capture ingest:** capture-v1 compatibility, timestamp ordering, frame parsing, queue/backpressure and transport metadata.
- **M2 — event-window diff:** deterministic baseline/event/post comparisons and event-correlated candidates.
- **M3 — counter/checksum candidates:** identify rolling counters and checksum-like fields only as hypotheses; do not generate live commands from them.
- **M4 — evidence packs and schemas:** portable event profiles, provenance, hashes, versioned schema and migration tests.
- **M5 — source/firmware regression:** compare firmware/transport revisions and preserve known-good fixtures.

### 41.4 UI and evidence requirements

The UI has five linked areas: CAN Learning (adapter/RX capture quality; RX-only), Experiment (timeline/markers/repeats), Analysis (candidate changes and source frames), Event Library (scope/provenance/status) and Automation Builder (trigger/conditions/provider/dry-run/audit plus the separately authorized active action path). User-facing text is Czech-first and explains candidate, confidence, verification and the distinction between observing a signal and executing a verified vehicle action.

A single experiment is never enough to claim semantic certainty. Preserve exact frame/time references and raw evidence. Shareable profiles omit VIN, credentials, device secrets and precise location by default.

### 41.5 Safety invariants

- Passive CAN capture is strictly RX-only and never emits a CAN frame or diagnostic request.
- Read-only OBD/UDS requests are a separate, explicitly started diagnostic session.
- Approved vehicle-control TX is a required product capability for executing created vehicle functions. It is a third, separate path governed by section 42.0; it is not prohibited by the RX-only capture rule.
- Never replay captured frames to a live vehicle.
- A correlated frame is a hypothesis, not proof of causation or a command.
- No immobilizer/key-pairing/security-gateway bypass or authentication circumvention.
- Unverified raw IDs/payloads cannot trigger executable vehicle actions.
- Simulator/replay tests precede physical validation; a real-vehicle write is never the first test.
- No automation may silently promote a candidate to a verified action.

### 41.6 Current implementation status

- CL-001: **SOFTWARE VERIFIED** on exact PR head `c6dae385baebed3809248a8a5026934a3d99014b`. Android Core CI `53020106368` passed, including Core tests, Android app debug build, Simulator compile, Kotlin lint and aggregate gate; CodeQL `53020106266`, diagnostic database `53020106517` and project audit `53020106287` also passed. Hardware/WiCAN physical validation and end-to-end UI exposure remain open; do not mark hardware acceptance complete.
- CL-002: **SOFTWARE VERIFIED** on exact PR head `3429c99dd7dcbc225895ec1fbf8f7a11767758cc`. Android Core CI `53049690750`, CodeQL `53049690767`, diagnostic database validation `53049690773` and on-demand project health audit `53049690790` all passed on that exact SHA. Physical capture semantics and end-to-end UI exposure remain open.
- CL-003: **SOFTWARE VERIFIED** on exact PR head `06e46d239c02c2cf098c4969495283a5cff02288`. Android Core CI `53075310773`, CodeQL `53075310794`, diagnostic database validation `53075310772` and on-demand project health audit `53075310741` all passed on that exact SHA. Differential analysis includes event-only and baseline-only layouts, DLC/layout changes, changed bytes/bits, exact nanosecond cadence, per-window timing classification and long-gap counts. Imported unsorted captures are sorted only in the analysis view and surfaced as quality warnings; empty/sparse windows, dropped frames and clock regressions are explicit warnings. Malformed frame layouts remain rejected by strict ingest validation. The analysis is offline-only and never creates executable commands.
- CL-004: **SOFTWARE VERIFIED** on exact code SHA `c4dc21fc660141bea7678077a0d68988ea316801`. Android Core CI `53122526745`, CodeQL `53122526699`, diagnostic database validation `53122526719` and on-demand project health audit `53122526724` all passed. The focused Core unit tests, Kotlin lint, Actionlint/zizmor, Czech documentation validation, simulator compilation and Android app debug build passed; simulator unit tests were skipped by path selection. Physical WiCAN PRO validation remains open. The evidence assessment is descriptive only and never authorizes TX or semantic verification.
- CL-005: **SOFTWARE VERIFIED** on exact code SHA `cc2f5dbf669bc2a92c7c803ac602950948644fc6`. Android Core CI `53140219777`, CodeQL `53140219673`, diagnostic database validation `53140219665` and on-demand project health audit `53140219658` all passed. Added a version-1 event library archive with exact raw capture JSON retention and SHA-256 integrity verification, vehicle/VIN and ECU/software scope, adapter firmware, transport/channel/bitrate, capture configuration, algorithm version and chronological verification history. In-memory library supports unique IDs and versioned export/import. Shareable export omits VIN by default; VIN can be explicitly included for private evidence archives. No durable storage/UI integration or executable-command authorization is implied. Physical WiCAN PRO validation remains open.
- CL-006: **SOFTWARE VERIFIED**; see exact implementation/workflow SHAs and CI evidence in section 41.2. Physical WiCAN PRO and UI integration remain open.
- CL-007: **SOFTWARE VERIFIED** on exact code/workflow SHA `0d0d0a8eac89338fb9fc4898b6aa9d79a22a6eab`; Android Core CI `53156298454`, CodeQL `53156298415`, diagnostic database `53156298465` and project audit `53156298785` passed. Physical BLE scanning/background lifecycle validation remains open.
- CL-008: **FOUNDATION SOFTWARE VERIFIED** on exact SHA `002e28a92daa5057a3e0b2f7d7d746c5737ff126`; Android Core CI `53163529404`, CodeQL `53163529441`, diagnostic database `53163529403` and project audit `53163529392` passed. No concrete Fleet API or Verified CAN provider is enabled.
- CL-009: TCP SLCAN bench-channel software foundation verified on exact SHA `fe7ebdf06c39820270cc389ebea448d95a50538d`; physical WiCAN PRO identity/configuration and isolated hardware RX/TX bench verification remain open. CL-010 (Czech-first UI and end-to-end acceptance) remains not complete.
- CL-003 validation uses focused CAN diff, capture, adapter, classifier and counter-filter regression tests with dependent app/simulator compilation; no scheduled validation is enabled. The base commit 558b871e0a310ba7adedd260a1b17380e008c13e exposed an undefined decoder-candidate API in GitHubDiagnosticDataProvider. The first consolidated CI run also exposed a missing OutlanderMeasurementVerification type in OutlanderPhevEvidenceSession; this amendment reuses the shared capability VerificationState and adds a round-trip test. The next run exposed stale unused LiveDataScreen imports, a call to a nonexistent ObdPidRegistry.all() API, and a test referencing an unimplemented DtcKnowledgeEntry/RepairIntelligenceResolver; these are corrected by removing unused imports, using the existing registry definitions and testing the existing RepairIntelligence model directly. The subsequent build isolated one Compose Sparkline drawLine overload error (missing explicit color), now fixed using the theme color. The unit-test compiler then found an out-of-range Int literal in the CAN frame fixture; 0xF8 is now explicitly converted to Byte. Do not mark CL-002 verified or merge PR #22 until Android Core CI and CodeQL pass on the exact final SHA.

---

## 42.0 Programmable buttons and controlled CAN TX

**Decision:** recorded 2026-12-20. The former blanket prohibition of CAN TX is superseded. Controlled CAN TX is an intended product capability, required for executing user-created vehicle functions, and is allowed only through a dedicated, reviewed command boundary. This does not change the RX-only nature of passive capture.

### 42.1 Separate providers and data paths

Keep these interfaces separate:

1. **Passive CAN RX:** observe and capture only.
2. **Read-only diagnostic provider:** explicitly initiated OBD/UDS requests with typed allowlists.
3. **Local action provider:** snapshots, bookmarks, reports, notifications and capture controls.
4. **MQTT/Home Assistant provider:** authenticated, predefined integration events.
5. **Tesla Fleet API provider:** official authenticated cloud actions and vehicle state.
6. **Verified CAN Command Provider:** only approved semantic CAN control actions.

No UI or automation rule may call a generic raw send(frame) API.

### 42.2 Verified CAN Command Provider

Every command template must be versioned and carry: semantic action ID, exact vehicle/build/software scope, bus, bitrate, message layout, source provenance, confidence, preconditions, expected state transition, timeout, stop/cancel behavior, rate/burst limits and read-back method.

The policy gate must enforce:
- default deny and a per-vehicle/per-command allowlist;
- exact capability and firmware checks;
- explicit user opt-in and action-specific confirmation;
- precondition re-check immediately before transmission;
- one-shot execution, idempotency and cooldown;
- hard message-rate/burst limits;
- cancellation and timeout;
- state read-back;
- no blind retry after an uncertain result;
- complete audit without credentials or unnecessary sensitive payloads.

A DBC entry or one correlated capture is not sufficient proof that a frame is a safe command. No raw hex console, arbitrary payload entry, unrestricted macro, replay-to-vehicle or generic J2534 transmit path is exposed to normal automation.

### 42.3 WiCAN PRO hardware and firmware verification

WiCAN PRO firmware documentation describes SLCAN/GVRET and CAN Monitor transmit capability in Normal mode; Listen-only is the passive observation mode. This proves a firmware-level TX capability, not that a specific bus, vehicle command or AutoDiag action is safe.

Before enabling TX, verify the exact hardware revision, installed firmware (do not assume stable 4.52 versus 6.x beta), exposed CAN channel, bus mapping, transceiver, bitrate, termination, sleep/wake behavior and transport. Start with passive Listen-only capture and bench/simulator tests. Do not silently upgrade firmware. J2534 PassThru remains outside the normal action path.

Tesla service document CD-20-17-001 describes a third-party CAN interface at X181/J1962 for applicable Model 3/Y configurations, including CAN-H/CAN-L and 500 kbit/s. Exact VIN/build applicability and the user's physical wiring must be verified; the bulletin is not Tesla endorsement of aftermarket control. Use a reversible adapter, not factory-wire splicing.

### 42.4 Reprogrammable low-cost physical buttons

The button sends a typed gesture/event, not raw CAN commands. AutoDiag resolves that event to a reviewed semantic action.

- **BLE HID:** simplest compatibility option for short/double/long key gestures; device allowlisting is still required because a HID keycode is not secure identity.
- **DIY BLE:** nRF52840-class board with physical buttons, battery management and USB-C data/configuration; secure BLE GATT configuration for mobile and USB-C configuration/update for PC.
- **Wi-Fi button:** ESP32-S3/C3 class board for powered devices; authenticated MQTT/TLS, per-device credentials, event IDs, replay/staleness checks.
- USB-C connector presence alone does not prove data/configuration support.
- One versioned profile format supports device selection, short/double/long assignment, typed action, bounded parameters, provider/capability/safety preview, USB-C or secure BLE transfer, read-back/hash verification and rollback.

### 42.5 Action catalogue and Tesla boundary

Candidate families include liftgate/frunk, locks, charging, climate, windows, lights/mirrors, diagnostics, notifications and Home Assistant. Every action must state its provider and verified capability. Use Tesla Fleet API first where the official endpoint supports the operation. Do not assume every S3XY feature is a CAN command.

Driver-assistance actions (steering, braking, acceleration, Autopilot or lane changes) are excluded. No automatic rule may unlock/open/close/actuate or alter security settings without explicit opt-in and an action-specific safety review.

### 42.6 Delayed liftgate-close example

The target example is a rear-button double press followed by a configurable 5/10/15-second countdown. Any further press, cancel action, loss of connection or failed precondition cancels it. Immediately before execution, re-check Park state, liftgate state, provider health and required safety conditions. The first implementation ends in hold-to-confirm; unattended close stays disabled until separate safety review. After one approved command, read back state and report success, rejection or uncertain outcome. The user must supervise movement and ensure the area is clear.


### 42.7 Approved default button-function catalogue

**Decision:** user-approved initial catalogue (2026-12-31). These ten functions are the first product/UI candidates for programmable physical buttons. This is a practical starting set, not a statistically proven popularity ranking.

1. **Glovebox — open the glovebox.** Expose only where the exact vehicle/build supports a verified provider and safe preconditions.
2. **Acceleration mode — select a supported drive/acceleration mode.** The app must show the exact available modes for the vehicle; do not assume names or availability.
3. **Regenerative braking — select a supported regen level.** Levels and semantics are vehicle/software-specific and must come from verified capability data.
4. **Mirrors — fold/unfold side mirrors.** Confirm current state and vehicle/park conditions before execution.
5. **Battery preconditioning — request battery preconditioning.** Require verified support, clear status/energy implications and cancellation behavior.
6. **Charge-port unlock — unlock the charging connector/port.** Require a verified charging/connector state and report the resulting state.
7. **Rear trunk — open the rear liftgate.** Require vehicle stationary/parked state, obstruction/safety checks where available and explicit action confirmation.
8. **Front trunk — open the front trunk/frunk.** Require verified vehicle capability, parked state and explicit confirmation.
9. **Seat heating — set supported seat-heating state/level.** Identify the seat and available levels explicitly; do not assume all seats or levels exist.
10. **Hazard lights — toggle or set hazard warning lights.** Prefer explicit ON/OFF semantics over an ambiguous toggle when the provider supports state-aware control.

**Implementation and compatibility rules:**
- These are semantic UI actions, not CAN IDs, payloads or ready-to-send commands. No CAN identifier, bit layout, payload, endpoint or undocumented protocol behavior is inferred by this catalogue.
- For each function, resolve availability and execution provider independently for the exact vehicle model, year, build, software/firmware and region. Tesla Model Y Performance 2023 is the initial reference vehicle, not proof that every listed function is available on it.
- Prefer the official Tesla Fleet API where it supports the exact operation. Use the Verified CAN Command Provider only after the command has independent evidence, exact scope and a completed safety review.
- Require explicit opt-in, action-specific confirmation, live precondition checks, bounded execution, timeout/cancel, read-back and audit. Fail closed for unknown, stale, unsupported or out-of-scope capabilities; never blind-retry an uncertain result.
- Show unsupported functions as unavailable rather than silently substituting a different action. Simulation/dry-run may display the catalogue before live providers are approved; live execution remains disabled until its provider and evidence gates pass.
- These ten defaults do not authorize driver-assistance control, arbitrary raw CAN transmission, captured-frame replay or security/immobilizer bypass.

---

## 43.0 CI, automated help, CAN communication, quality checks and audit

### 43.1 CI baseline reliability and efficient execution

**Implementation status:** VERIFIED. Core/app/simulator regression validation passed on code SHA `3d1be62757559de76e751af393b34adc67037064` (Android CI `52755096592`; CodeQL `52755096635`). Final workflow/delta-recovery validation passed on SHA `5e1c079b5103696290f7446feac4cf21b12318db` (Android CI `52756297248`; CodeQL `52756297476`).

- Every PR targeting `main` and every push to `main` reaches the lightweight detector and stable `Android CI result` aggregator. Documentation-only changes do not trigger Android builds or Core tests.
- Initial/reopened PRs compare base-to-head. On PR synchronize, the detector checks whether the previous PR head has a successful Android CI run. If yes, it compares only the new update; if the prior run is absent, failed or cancelled, it conservatively includes the prior unverified update window. If the previous SHA is unavailable, it falls back to the current head's parent. This avoids both repeated full-PR testing and silently losing changes from cancelled runs.
- Core test-only changes run only the corresponding changed Kotlin test classes. Non-Kotlin test data changes conservatively run the complete Core suite.
- Core production-source changes run the complete Core suite by default. Narrow files with dedicated regression coverage use explicit mappings: `CanCaptureJson.kt` → `CanCaptureJsonTest`; `SimulatorWiCanTransport.kt` → `SimulatorPathTest`; `VinAudit.kt` → `VinAuditTest`; `CapabilityDiscovery.kt` → `SimulatorPathTest` and `VinAuditTest`.
- App-only changes run `:app:assembleDebug`. Simulator changes run simulator compilation, and simulator unit tests when simulator test sources changed. Shared Core changes also compile dependent app and simulator modules.
- Workflow-only changes run Actionlint against all repository workflows, not the complete Android build. Build-system configuration changes and unknown Android paths remain conservative and select the broader checks.
- Core test reports are uploaded even when tests fail, preserving XML and HTML evidence for diagnosis.
- The always-run `Android CI result` job fails if detection fails or any selected job fails, and accepts only intentionally skipped jobs. Configure this stable check as the required Android CI branch-protection check; do not require individual conditional jobs.
- A manual `workflow_dispatch` defaults to full validation; the operator can explicitly disable that input to use path selection.
- CodeQL remains an independent security gate and is not path-selectively weakened. No security scanner, regression test or safety gate is removed.
- The Feature Architect workflow's YAML block-scalar defect and ShellCheck findings were repaired; Actionlint now validates the complete workflow set.
- Verified on SHA `3d1be62757559de76e751af393b34adc67037064`: Core regression tests (`SimulatorPathTest`, `VinAuditTest`) PASS; Android app debug build PASS; simulator compilation PASS; Actionlint PASS; `Android CI result` PASS; CodeQL PASS. The Core test job completed in 1m 41s.
- Final workflow-only/documentation follow-up on SHA `5e1c079b5103696290f7446feac4cf21b12318db` changed only the Android CI workflow and this plan. The detector found the previous successful Android CI run and selected Actionlint plus the aggregator only; Core tests, app build and simulator compile were intentionally skipped. Actionlint, aggregator and CodeQL all passed. This verifies the fast path for small workflow/documentation updates.
- The earlier 25-minute full-suite run was an over-selection caused by workflow paths being mapped to all Android jobs. It did not establish the entire 98-file Core suite as green. The affected regression cases discovered there were corrected and the directly relevant tests passed; this plan does not claim that the full suite was run.
- Simulator/replay validation remains offline. No job connects to WiCAN hardware or sends CAN traffic to a vehicle.
- One cohesive numbered point is one commit. Do not commit each minor edit; a failed gate blocks marking the point verified, not the next documentation update.

### 43.2 CAN Protocol Audit

**Implementation status:** VERIFIED on exact SHA `ddd83066cec72f99455b0ff87187765dd8621ce7` (Android Core CI run `52770512937`; CodeQL run `52770512933`).

- Enforce standard 11-bit and extended 29-bit identifier ranges, classic-CAN DLC 0..8, exact payload length and strict hex parsing.
- Preserve remote-frame DLC separately from payload bytes; carry it through SLCAN decode/encode, capture-v1 JSON and CSV evidence. Older v1 JSON remote captures without the new optional field remain readable with DLC 0 because the original requested length cannot be reconstructed.
- Bound unterminated SLCAN input; oversized lines are discarded through the next CR and reported as parser diagnostics.
- Preserve arbitrary TCP chunk boundaries and CRLF handling. The active transport bridge exposes malformed/oversized input through a separate error flow; invalid input never becomes a CAN frame.
- Preserve deterministic timestamp behavior: frames in one transport chunk retain input order and may share that chunk's monotonic timestamp; later chunks receive later monotonic timestamps.
- Reconnect correctness: WiCanTransport exposes an atomic TransportConnectionSession(state, generation). The generation increments after every successfully established connection, including automatic TCP reconnects. A generation change remains observable even if StateFlow conflates short-lived DISCONNECTED/RECONNECTING states.
- SlcanCanFrameStream now establishes its initial state and RX subscriptions synchronously, collects incoming bytes only while connected, cancels and joins the previous session-scoped reader before starting the next one, and resets its decoder both at each session boundary and when a reader is cancelled. Partial bytes can never be joined to bytes from a later connection.
- TCP reader binds reads to the concrete socket instance for the active session. Reconnect opens a new socket and publishes a new generation only after the connection succeeds. A cancelled/stale reader cannot overwrite the state of a newer connection attempt.
- The session contract is implemented by TCP, simulator, replay and Android simulator transports. The legacy top-level core/ tree is not included in android/settings.gradle.kts and uses a separate legacy interface; it is intentionally not changed by this Android transport fix.
- Regression tests cover split chunks, malformed input, rapid reconnect with intermediate states deliberately skipped, stale partial-frame rejection, ignoring incoming bytes while disconnected, a real local TCP server that forces automatic reconnect and checks generation advancement, and the existing ELM327 read-only command safety boundary.
- CI maps the changed transport/stream files to their focused regression test classes while compiling dependent app and simulator modules. This avoids launching the entire 98-file Core test suite for this narrowly scoped contract change; all test sources still compile as part of the selected Core test task.
- All SLCAN capture and decode paths remain passive RX. This change adds no CAN transmit path and does not send data to a vehicle.
- Exact-SHA Android Core CI and CodeQL remain the final verification gate. Do not mark this point closed until the focused tests, app build, simulator compile, Actionlint, aggregate Android CI and CodeQL all pass on the same final code SHA.

Automated protocol checks must continue to cover SLCAN fragmentation, CR/LF boundaries, malformed/partial frames, standard and extended identifiers, RTR/error flags where supported, DLC/payload validation, timestamp monotonicity, ordering ties, reconnect boundaries and capture-v1 compatibility. Check that parser errors are visible and never silently become valid frames.

### 43.3 CAN Test Lab and golden fixtures

**Implementation status:** IMPLEMENTED AND VERIFIED on exact code SHA `89ff650e237ebca982a6804eb27f8fcdc5515468` (Android Core CI run `52848949594`: focused `CanGoldenFixtureTest` and `SlcanCodecTest` passed; aggregate `Android CI result` passed; CodeQL run `52848949611` passed). The fixture-resource path selector correctly avoids the full Core suite and runs the relevant golden test.

- Store versioned, human-readable fixtures under `android/core/src/test/resources/can-fixtures/`; fixtures are test-only and never enter a live transport.
- The SLCAN golden corpus covers standard and extended data frames, standard and extended remote frames, zero-length payloads, malformed/unsupported frame types, invalid identifiers/DLC and payload-length mismatches.
- Golden tests verify decoded frame type, identifier, DLC, payload, encode/decode round trips and rejection of malformed records. Expected results are explicit in the fixture rows rather than inferred from the implementation under test.
- A capture-v1 compatibility fixture verifies that historical remote-frame JSON without the later optional `remoteDlc` field remains readable and maps the unknowable legacy DLC to 0.
- The fixture test also checks deterministic CSV export and offline mining outcomes for event-only identifiers, changed payload bytes, an identical-payload negative control and post-window exclusion. Existing focused tests remain responsible for timestamp ordering, reconnect reset, fragmentation, CRLF and oversized-line behavior.
- Every fixture corpus change must update its `README`/revision metadata and expected output in the same cohesive change. Do not use real-vehicle captures as golden truth unless their provenance, vehicle scope and consent are recorded.
- Fixtures are passive evidence only: no replay-to-vehicle, CAN TX, inferred command or action trigger is permitted.
- Implementation now also covers a counter byte beside an unknown checksum-like byte (without inventing a checksum decoder), sparse traffic with repeated long gaps, fragmented oversized-line recovery, and repeatable identical mining experiments. Existing sparse counter tests remain in place. The fixture corpus remains synthetic and offline-only. Focused Core regression tests, the aggregate Android CI result and CodeQL must pass on the exact final code SHA before this point is closed. Actionlint is run when workflow files change; the selector change was already linted in the preceding workflow-validation run.
- CI failure diagnosis (run `52772960992`, exact SHA `2220d8cf`): the Kotlin compilation completed, but the test task was cancelled at the 60-minute job timeout. The workflow log showed `CORE_TEST_ALL=true` alongside the intended `CanGoldenFixtureTest` and `SlcanCodecTest` selection. Root cause: the generic `android/core/src/test/*` path rule treated fixture resources as a reason to run all Core tests. A more specific `android/core/src/test/resources/can-fixtures/*` rule now selects only `CanGoldenFixtureTest`; this narrows validation without suppressing tests. Re-run and inspect the exact-SHA results before closure.

### 43.4 Safety architecture gate

**Implementation status:** VERIFIED on code SHA `ec28c31245f6434d91f2ec9a66a6e02497ab3eff`. The legacy top-level `core/` source tree is not included in `android/settings.gradle.kts`; this point governs the active Android `:core` and `:simulator` modules.

**Scope clarification (2026-12-31):** The implementation described below is an interim safety gate, not the final product capability boundary. On that historical SHA, `WRITE_COMMAND` was intentionally blocked because the production TX provider had not yet been implemented. This temporary block must be lifted only by implementing and validating the controlled-TX path in section 42.0. It must not be interpreted as a permanent ban on active vehicle commands or as a requirement that the finished application remain passive.

- `WiCanTransport` exposes `sendDiagnosticRequest(ReadOnlyDiagnosticRequest)`, not generic `send(ByteArray)`. Request construction is private and the parser accepts only a strict allowlist of adapter setup/query commands and read-only OBD services (01, 03, 06, 07, 09, 0A). Write/control services (04, 08 and UDS write/control services), arbitrary AT commands, malformed text and control-character injection are rejected before reaching the transport.
- TCP, simulator, replay and diagnostic-capture decorator implementations accept only that typed request. Raw serialization remains internal to the transport module, and the TCP transport refuses diagnostic writes unless it is explicitly connected in ELM327 mode. Replay remains a local fixture-driven test transport; it cannot route output to a live transport.
- SLCAN capture/decoder/mining APIs remain receive-only and expose no transmit method. Capture markers are annotations, not commands.
- Added the opaque `VerifiedCanCommand` / `VerifiedCanCommandProvider` contract. The command carries vehicle scope, definition revision, verification evidence and explicit operator-authorization reference, but no raw CAN ID/frame/payload. No production provider is implemented or enabled.
- On the verified SHA, automation rules default to disabled and `WRITE_COMMAND` is blocked because no production TX provider is implemented yet. This is an interim implementation state. The target is to enable only explicitly authorized, verified semantic commands through the section 42.0 provider and policy gate; raw mining candidates must never connect directly to executable actions.
- Focused regression tests on that SHA verify read-only ELM327 request framing, refusal of diagnostic writes in SLCAN mode, rejection of non-positive command expiry metadata, and the temporary `WRITE_COMMAND` deny state. Future TX-provider tests must cover both authorization success for an exact verified command and fail-closed behavior for wrong vehicle/build, missing consent, stale preconditions, expired authorization, rate-limit violations, cancellation and uncertain outcomes.
- **Exact-SHA verification:** Android Core CI run [52854431164](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52854431164) passed, including Core unit-test job `163620070152` and the aggregate `Android CI result`. The selected classes were `AutomationSafetyBoundaryTest`, `VerifiedCanCommandTest`, `ReadOnlyDiagnosticRequestTest` and `TcpWiCanTransportTest`; Gradle reported `BUILD SUCCESSFUL in 1m 40s`. CodeQL run [52854431148](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52854431148) also passed on the same SHA. Test reports are retained as artifact [18283597164](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52854431164/artifacts/18283597164).
- App build, simulator compile/tests and workflow lint were skipped by the path selector because this validation commit changed only focused Core test sources. The CodeQL build and focused Core test job both ran successfully. This point does not claim a full 98-class Core suite or physical hardware validation.
- No production CAN TX provider was implemented by this point. The required next implementation must add the controlled provider, policy enforcement, bench validation and explicit physical-hardware gate described in sections 42.0 and 43.8. The absence of TX in this historical commit is not the final product requirement.

### 43.5 Help and documentation validation

**Status: VERIFIED on code SHA `282dd2684154c324f48bdae96a2c3e75c4ec26de`.**

- Added the Czech user guide `docs/USER_GUIDE_CS.md`. It explains transport/connection states, capability availability, verification levels, confidence vs. heuristic scores, data provenance, VIN/session scope, unavailable vs. error, passive CAN capture/mining, battery/Riso context, automation action classes and current implementation limits.
- Corrected the live-data preview UI: values are generated by the screen and are not real vehicle readings. The title, sampling label, per-signal state and communication metrics now explicitly say `SIMULATED`; the misleading `MEASURED` label was removed.
- Added the active Android `DiagnosticHelp` text catalogue and connected tooltips to Live Data and the RAW CAN monitor. `InfoTooltip` now opens on tap and exposes an accessibility content description. The RAW CAN screen explicitly states RX-only behavior and the help explains that filtering/pause do not transmit or stop vehicle-bus traffic.
- Clarified `help_content_schema.md`: it is a content contract, not an automatically loaded runtime catalogue. Updated the tooltip component specification and linked the Czech guide from README.
- Added `.github/scripts/validate_help_docs.py` and a path-selected CI job. It validates the guide/README local links, Markdown fences, JSON examples when present, required state/provenance/action/confidence coverage, active tooltip wiring and unique ordered plan sections 43.1–43.10.
- **Exact-SHA verification:** Android CI run [52858582171](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52858582171) passed; aggregate job `163635586601` succeeded. Czech help validation job `163634322053` passed, Actionlint job `163634322110` passed, and Android app debug build job `163634322169` reported `BUILD SUCCESSFUL in 2m 13s`. CodeQL run [52858582223](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52858582223) also passed on the same SHA.
- Core unit tests and simulator compile/tests were correctly skipped by the path selector because this point changed app UI/help/docs/workflow only. This gate does not claim UI instrumentation tests or physical-vehicle validation.

### 43.6 Static analysis and workflow security

**Implementation status:** Implemented; exact-SHA CI and security-audit verification pending.

- Added pinned ktlint 2.0.0 and an official-style `.editorconfig` for Kotlin and Gradle Kotlin DSL. The first full baseline audit found 3,794 existing style findings (3,648 auto-correctable and 146 requiring manual attention); its report is retained as artifact [18317041877](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52934766226/artifacts/18317041877). To avoid hiding this debt or forcing a huge unrelated reformat, the blocking gate checks only Kotlin files changed by a commit; manual full validation can still run the entire repository audit. The downloaded standalone binary is verified against the release SHA-256.
- Added zizmor v1.34.0 in auditor mode alongside Actionlint. It audits every workflow whenever workflow definitions change; findings are emitted as CI annotations. Online audits are disabled in this job to keep results deterministic and avoid granting extra token permissions.
- Pinned third-party GitHub Actions to reviewed immutable commit SHAs (checkout, setup-java, setup-python, upload-artifact, Gradle setup, github-script and CodeQL). Disabled persisted checkout credentials because subsequent steps do not need Git push credentials.
- Reviewed workflow token scopes: Android CI and database validation remain read-only; CodeQL alone has security-events write; Feature Architect retains only contents read and issues write because it creates proposal issues.
- Fixed shell template injection in Feature Architect: branch, SHA and dispatch focus are now passed through environment variables and printed as data, not interpolated into shell source. Its GitHub Script continues to consume focus through process.env.
- No automatic dependency-upgrade workflow was added. Kotlin lint is a separate selected job; workflow security runs only when workflow files change, avoiding duplicate work on ordinary documentation or app-only changes.

### 43.7 Evidence and diagnostic-data auditor

**Implementation status:** VERIFIED on exact source SHA `bdd3b883aa7319eb163153d5a6c5e0633a98b715` (2026-12-31).

- Added `tools/validate_diagnostic_data.py` to audit the versioned `diagnostic-data/` dataset without mutating source facts. It checks manifest schema/version and record counts, per-file SHA-256 integrity, unique IDs, verification-state values, source provenance, ECU/signal vehicle references and reconstruction-candidate evidence.
- Added candidate promotion checks: `VERIFIED` requires wire/decoder evidence; optional status history must be valid, monotonic and end at the current state. `REJECTED` is terminal. Candidate records remain separate from production definitions.
- Added regression tests for count mismatch, hash mismatch, broken provenance, broken vehicle references, duplicate IDs and premature promotion. The diagnostic database workflow now runs both the existing pack validator and the new auditor/tests when `diagnostic-data/**` changes.
- Corrected the existing manifest's signal count from 29 to the actual 14, aligned the manifest dataset version to 0.1.2, and populated SHA-256 hashes for all four normalized data files. One signal currently lacks explicit vehicle scope; it is surfaced as a warning, not silently assigned to a vehicle.
- The audit is read-only: it reports errors/warnings and never edits definitions, changes verification state or enables a diagnostic request. It does not claim that a candidate or metadata definition is validated against a physical vehicle.
- **Exact-SHA CI evidence:** Diagnostic database validation run [52950591456](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52950591456), Android Core CI run [52950591365](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52950591365) and CodeQL run [52950591391](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52950591391) all completed successfully on the exact source SHA above. Android Core CI correctly skipped Android-only build/test jobs because this change set did not modify Android sources.

### 43.8 Hardware integration gate

**Target:** validate both halves of the product on physical WiCAN PRO: passive RX learning/capture and controlled TX execution of approved semantic vehicle actions. RX-only applies to the learning pipeline; it is not a restriction on the complete application.

- Hosted public CI remains simulator/fixture-only and must never connect to a user's vehicle or send vehicle commands.
- Hardware identity gate: record exact WiCAN PRO hardware revision, firmware/build, enabled CAN channel, bus mapping, bitrate, transport mode and adapter wiring. Unknown or mismatched values fail closed; do not silently change firmware or vehicle configuration.
- RX gate: verify Listen-only/passive capture, timestamp continuity, frame-loss accounting, parser recovery and reconnect/session isolation.
- TX bench gate: use an isolated bench/simulator target first. Verify the approved provider can transmit only a reviewed, vehicle-scoped command template; arbitrary raw frame/payload transmission and replay-to-live-vehicle remain unavailable to normal automation.
- Command policy gate: require explicit opt-in and action-specific confirmation, exact vehicle/build scope, current preconditions, runtime authorization/expiry, bounded rate/burst, one-shot/idempotency, timeout/cancel, read-back and audit. Deny stale, unknown, unverified or out-of-scope commands. Never blind-retry an uncertain result.
- Physical vehicle gate: after bench success, run only an explicitly approved, reversible, low-risk action with the vehicle stationary and under direct operator supervision. Confirm pre-state, command result and independent read-back; stop on unexpected response, bus errors or loss of communication. Expand the action catalogue only after each action has its own evidence and review. A real-vehicle write must never be the first test.
- Completion evidence: attach exact hardware/firmware/vehicle scope, test protocol, command-definition revision, authorization evidence, before/after state, read-back, capture/log hashes, result and reviewer. Redact credentials and unrelated personal data.
- **Current status:** the protocol-level SLCAN TX session foundation is implemented; TCP/bench integration, production semantic-command provider, physical RX/TX validation and vehicle evidence remain open. Do not mark 43.8 complete based on unit tests or documentation alone.

#### 43.8.1 SLCAN TX protocol/session foundation

**Implementation status: VERIFIED (software/protocol-session scope only).** PR validation run [53005820187](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/53005820187) on code head `2c76b696d6171b42d1c7e479f7c6a4907228857a` passed the focused `com.autodiag.core.control.SlcanTxSessionTest` job (`BUILD SUCCESSFUL in 1m 13s`), Actionlint, Kotlin lint, Czech help/docs validation and the aggregate Android CI result. CodeQL run [53005820186](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/53005820186) also passed on that code head. The later descendant commits through `ee9a6468b8e245d434c0ea0556396e87d0bf03e8` changed only workflow definitions and documentation, not the SLCAN implementation or its tests. This closes the protocol/session foundation only; it does not verify a production provider, TCP/bench integration or physical WiCAN/vehicle TX.

- Inspected upstream WiCAN firmware source at `b44b3998f4ebf7c4b4eeb8ad12df75738de67c10` and recorded the CR-terminated SLCAN command/acknowledgement behavior, including the distinction between normal open (`O`) and listen-only (`L`).
- Added an internal, transport-agnostic session state machine that requires acknowledged open before a frame, serializes operations, rejects remote frames, faults closed on uncertain ACK and never blindly retries.
- Added deterministic tests for command order, rejected operations, failed open, uncertain ACK and explicit disconnect recovery.
- Added `docs/reference/WICAN_SLCAN_TX_PROTOCOL.md`. The upstream source is treated as a protocol reference only; firmware 4.52 stable and 6.0 beta compatibility are not assumed identical.
- Scope: fake-channel unit tests only. No TCP adapter, production command provider, Tesla command definition, live CAN transmission or physical hardware validation is claimed.

### 43.9 On-demand read-only project audit

**Status: VERIFIED.** Exact source SHA: `c19a394e7d63b696f63e148169143ea4638dc0f7`.

- All automatic weekly schedules have been removed by user decision (2026-12-31): Android full validation, project audit, CodeQL, diagnostic database review and Feature Architect proposal generation. Relevant validation workflows remain available on pull requests/pushes and by manual dispatch; Feature Architect is manual-only.
- The deterministic Python auditor checks the presence of plan sections 43.1–43.10, the explicit passive CAN Learning / controlled TX product boundary, the hosted-CI simulator/fixture-only boundary and the presence of CI evidence links. It inventories TODO/FIXME/HACK debt as warnings, not automatic failures.
- The workflow uploads the Markdown report as a 30-day artifact. It has only `contents: read`, no issue/PR write permissions, no automatic edits and no commit/merge behavior.
- Scope limitation: this static audit does not fetch external links, query GitHub run conclusions, infer untested code coverage or validate physical WiCAN/vehicle behavior. A PASS is not a safety or hardware certification.
- Regression tests cover missing plan, missing safety boundaries, debt warning semantics and report disclaimers.
- Exact-SHA PR checks: weekly audit run `52963275945` PASS; diagnostic database run `52963275948` PASS; Android Core CI run `52963276020` PASS; CodeQL run `52963275995` PASS. All four report head SHA `c19a394e7d63b696f63e148169143ea4638dc0f7`.

### 43.10 CI evidence and artifacts

**Status: VERIFIED.** Implementation and exact-HEAD CI verified on source SHA `3a1d51b2234d0da53965ec55e0d1af2faa9dce5b`.

- Android Core CI run [52964422628](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52964422628) — **SUCCESS**.
- Project health audit run [52964422644](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52964422644) — **SUCCESS**.
- Diagnostic database validation run [52964422667](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52964422667) — **SUCCESS**.
- CodeQL Advanced Security run [52964422647](https://github.com/sirvan0010-alt/AutoDiag-WiCAN-Pro/actions/runs/52964422647) — **SUCCESS**, including build and analysis.
- Evidence manifest/summary and SHA/run-specific artifacts were verified to exist for the corresponding CI runs. The artifacts preserve the distinction between passed, skipped and not-selected jobs; they do not claim physical hardware validation or generated coverage.
- This verifies the CI evidence/artifact implementation only. It does not certify physical WiCAN PRO or vehicle behavior.

- Android Core CI now creates a machine-readable `manifest.json` and Markdown summary for every run, including failed runs. The evidence records repository, exact commit SHA, workflow run ID/URL, attempt, event/ref, selected test scope and each selected/skipped job result. Skipped jobs are explicitly not represented as passed.
- The evidence bundle is uploaded under a SHA- and run-specific artifact name with 30-day retention. Its scope disclaimer distinguishes independent CodeQL analysis and physical WiCAN/vehicle validation.
- Core unit-test reports, Kotlin lint output, Actionlint output, simulator test reports and the Android debug APK are uploaded as separate SHA/run-specific artifacts with 7-day retention where applicable. Project audit reports remain retained for 30 days.
- CodeQL findings remain published through GitHub code scanning (its own exact-SHA workflow), rather than duplicating SARIF as an ordinary build artifact.
- Hosted CI remains simulator/fixture-only: no real vehicle connection or CAN transmission is performed.
- Coverage is not fabricated: no coverage report is claimed until a coverage tool/report is configured and actually generated. CAN fixture audit outputs are represented by their dedicated test job logs/results; no claim of physical capture evidence is made.
- **Verification:** pending on the resulting exact commit SHA.

---

## 44.0 External research and evidence source strategy

### 44.1 Source priority

1. Official OEM service/wiring documentation and official API documentation.
2. Exact-generation/vehicle-scoped signal databases and standards.
3. Reproducible open-source implementations with inspected commit and license.
4. Independent public research and bench evidence.
5. Controlled passive captures from the exact vehicle/build.
6. Community observations, clearly marked as lower-confidence research.

### 44.2 Primary research sources

- CAN/UDS architecture: outlandnish/tm3diag.
- Tesla Model Y signal candidates: talas9/tesla_can_signals, OBDb/Tesla-Model-Y.
- Telemetry/history: bassmaster187/TeslaLogger, tfoldi/fleetwise-iot-tesla3.
- Android/live dashboards: ekr/candash, tomas7470/tesladash.
- BMS observation architecture: clowrey/S3XY-BMS.
- Vehicle identity: teslahunt/tesla-vin.
- Tesla API/control vocabulary: timdorr/tesla-api, barnybug/tesla-cli, then current official Tesla Fleet API documentation.
- Vehicle feature/actuator references: Tesla official service documents, Model Y checklist, liftgate/door-handle/charge-port projects, clearly scoped as references.
- Defensive architecture: dimitrypo/openpilot and security research only for architecture/provenance lessons; do not import autonomous-control or exploit behavior.

### 44.3 Extraction record and reuse rules

For each external source record URL, owner/repository, inspected commit SHA, inspection date, license, useful files, extracted concept/data, classification (KEEP/ADAPT/VEHICLE_SPECIFIC/CONTROL/REFERENCE/REJECTED), target module, confidence, verification state, conflicts and safety limits. External code is reference architecture, not a runtime dependency or automatic proof of vehicle behavior. No proprietary binaries, encrypted databases, credentials or protected service content are copied.

### 44.4 Known conflicts and unresolved evidence

Tesla Model Y CAN 306 pack-current candidate and FleetWise Model 3 CAN 306 definition differ in encoding/bit layout. Preserve both with vehicle scope; do not merge or claim corroboration. Model 3 data is not automatically Model Y truth. VIN/model-year identity selects candidates but does not prove signal correctness. Cloud/API state, CAN state and UDS state remain separate evidence domains until independently correlated.

---

## 45.0 Community data contribution and privacy

### 45.1 Consent and data minimization

Contribution is opt-in and versioned: grant, decline and revoke. Default public contribution contains aggregated PID statistics and DTC counts, not raw VIN, precise location, credentials, device secrets or unrestricted free text. Client-side anonymization and PII screening are mandatory. Re-check consent immediately before upload; revoke/decline clears the local pending queue.

### 45.2 Storage and upload

Use a local queue with retry/backoff and a production ingestion endpoint with TLS, authentication, rate limiting, abuse controls and schema validation. Persist queue/configuration using Room or DataStore rather than volatile in-memory state. Keep GitHub write credentials out of the Android app.

### 45.3 Production release gate

Before public ingestion is enabled, provide user-facing privacy information, revocation controls, retention/deletion policy and a privacy/DPIA review appropriate to the deployment. Link ingestion to AutoDiag-WiCAN-Diagnostic-Data only through a documented versioned contract.

---

## 46.0 Deferred product features and proposals

These are retained product targets, not promises of current support. Prioritize only after their dependencies and evidence gates are met.

### 46.1 Standard OBD-II and technician features

Freeze frame, readiness/I/M, multi-ECU DTC, Mode 05/06 where supported, Mode 09 identification, performance tests (for example 0–100 with GPS/OBD context), pre-STK/emissions summary and verified firmware capability probing.

### 46.2 EV/PHEV and vehicle history

Battery/cell heatmaps, charging curves, charge-cost tracking, 12 V/HV vampire-drain trends, drive-unit data, thermal matrices, offline last-known state, multi-vehicle/multi-device sessions and historical fingerprints. Every value remains scoped to what the vehicle actually exposes.

### 46.3 UI, export and integrations

Centralized Czech tooltips, drag-and-drop profile dashboards, state-aware notifications, community-verified signal import (initially UNVERIFIED), MDF4/ASAM export, geofencing and Home Assistant/MQTT. Sampling calibration is READ-only, gradually increases load, stops on bus errors and returns PARTIAL/INTERRUPTED as valid outcomes; implement only after simulator and physical WiCAN validation.

### 46.4 Advanced/professional actions

Custom PID, trip computer, component monitoring and deeper EV/PHEV BMS are READ-first. Coding/adaptation/service functions remain a separate high-risk WRITE area, Expert-mode/opt-in only, with exact vehicle scope, backup/recovery, simulator validation and explicit safety review.

---

## 47.0 Open research questions

The following Car Scanner 2.1.50 extraction questions remain open and are not permission to guess:

1. Mitsubishi isolation / 21 01: request/response mapping requires method-level evidence and preferably runtime capture.
2. Exact CAN arbitration IDs and ECU addressing: reconstruct request/response headers; do not promote guessed IDs.
3. ISO-TP implementation parameters: PCI parsing, block size, STmin and timeout values require code-level reconstruction.
4. ISO 9141-2 / SAE J1850 boundary: identify the actual low-level decoder implementation.
5. Embedded Mitsubishi database: extract the SQLite/resource bytes and schema before using it.
6. Consult 3 wire format: reconstruct exact frame/request construction before implementation.


## CI follow-up — 2026-12-30

- The first selective-CI run on `d3ea2c92d23e2a8f3ab639152975e863dd48cb2e` passed path detection, Android app debug build and CodeQL.
- Simulator compilation exposed a real compile defect: `SimulatorTransport` did not implement the newly required `WiCanTransport.metrics` StateFlow.
- Fix: implement simulator transport metrics using the same `TransportMetrics` contract as the core simulator; initialize/reset connection metrics and account for synthetic TX/RX bytes/chunks. This remains entirely in-process and cannot transmit to a vehicle.
- Core unit test status from the initial run was not yet conclusively available in the retrieved job log; verify it on the next exact HEAD.
- Do not mark CI optimization complete until the corrected run passes and the changed-path scenarios are verified.


## CI follow-up — 2026-12-30 (selective CI correction)

- Exact tested base before this correction: `4133db13127eae08f94e88f437d962261b8e3e4c`.
- On that SHA, path detection succeeded, Android app debug build succeeded and CodeQL succeeded. Simulator compilation failed because `SimulatorTransport` called the Core module's `internal` `ReadOnlyDiagnosticRequest.toWireBytes()` method. Core unit tests were still running when inspected; they are not recorded as passed.
- Corrective change: Simulator now calculates the byte count from the already validated ASCII command plus the ELM carriage return. This preserves exact TX-byte metrics without widening the Core serialization API or creating any live transport path.
- Corrective change: changes under `android/core/src/main/**` now select Core unit tests, Android app build **and Simulator compilation**, because Simulator consumes Core public APIs.
- Initial workflow-path mapping was overinclusive and has since been replaced by a dedicated Actionlint job; workflow-only changes no longer launch the Android build/test set.
- The workflow retains an always-run `ci-result` aggregator; skipped jobs are accepted only when the detector intentionally did not select them. Unknown Android/build/workflow paths remain conservative.
- Final completion gate: the corrected exact HEAD must pass Core unit tests, app build, Simulator compile, aggregate Android CI and CodeQL. Then validate docs-only, Core test-only, Core production-source, app-only and Simulator-only selection behavior from the workflow's path map or dedicated test runs. Keep PR #22 in Draft until exact-HEAD checks pass.


## CI follow-up — 2026-12-30 (workflow-aware selection and regression coverage)

- The previous exact-HEAD run exposed that `.github/workflows/**` was grouped with Android build inputs. A workflow-only change therefore launched the entire Core unit-test suite even though no Core production code had changed.
- That full-suite job reached its 25-minute timeout. Its available log showed failing assertions in DTC decoding, oscilloscope event correlation, simulator discovery/RPM, VIN audit, automation cooldown and CAN capture JSON. The run did not provide a complete green/failed suite result; it was cancelled by the timeout and must not be reported as passed.
- CI selection is now split by responsibility: workflow-only changes run Actionlint; changed Core test files run only their corresponding test classes; Core production changes run the complete Core suite except for four explicitly mapped files with dedicated regression coverage; app-only and simulator-only changes retain their own build/test paths. Unknown Android/build paths remain conservative.
- Core test reports are uploaded even on failure, so future failures retain actionable XML and HTML evidence.
- Regression corrections included in this change: the U1123 fixture now uses the correct first DTC byte; the oscilloscope capture range includes its in-capture event; Mode 01 RPM unit assertion matches the registry's canonical `rpm`; the simulator uses a valid 17-character synthetic VIN; the VIN audit fixture provides the complete 17-byte VIN for each ECU; the automation edge/cooldown test waits beyond its configured 60-second cooldown; CAN JSON now preserves the frame timestamp independently from the capture-record timestamp and preserves a null timestamp for remote frames while remaining backward-compatible with older v1 artifacts.
- **Final verification:** the targeted Core tests, app build, simulator compile, workflow lint and aggregate Android CI passed on SHA `3d1be62757559de76e751af393b34adc67037064`; CodeQL passed independently. The full 98-file Core suite remains unverified, as documented in 43.1.


## CI follow-up — 2026-12-30 (workflow lint and PR delta selection)

- Actionlint exposed a pre-existing YAML syntax defect in `.github/workflows/feature-architect.yml`: an unindented JavaScript template-literal body escaped the `github-script` block scalar. Replaced the multiline template literal with a JavaScript string array joined by newlines, and moved the optional focus input into an environment variable to avoid interpolating event data into JavaScript source.
- PR path detection distinguishes initial/reopened PR validation from subsequent synchronize events. Initial/reopened PRs compare base-to-head; synchronize events check the previous head's Android CI result and compare only the new update when it passed, otherwise including the prior unverified update window.
- The synchronize delta is deliberately conservative when no valid prior SHA is available; it falls back to the full validation path rather than silently skipping checks.
- **Verified:** Actionlint parsed every workflow successfully on the final validation run; selected regression tests and dependent builds passed.


## CI follow-up — 2026-12-30 (lint and cancelled-run recovery)

- Actionlint's first pass identified ShellCheck style findings in the Feature Architect signal-collection step after the YAML syntax issue was corrected. Replaced `grep | wc -l` and `ls | wc -l` patterns with count-safe `grep -c`/ `find` pipelines; the next Actionlint run must confirm the complete workflow set is clean.
- On PR synchronize, the detector reuses a previous head only when its Android CI run passed. If the previous run was cancelled or failed, the detector includes the preceding unverified update window. Initial/reopened PRs still receive full base-to-head validation.
- **Verified:** the exact PR head passed targeted Core regression tests, app build, simulator compile, Actionlint and CodeQL (run IDs `52755096592` and `52755096635`).


## CI follow-up — 2026-12-30 (VIN hex-payload regression)

- The corrected VIN audit fixture exposed a parser correctness risk: hexadecimal Mode 09 payloads consist only of characters that also belong to the VIN alphabet. Searching the raw hex text first can therefore fabricate a 17-character VIN from hexadecimal digits instead of decoding the ASCII payload.
- `VinResponseParser.extractVin` now recognizes sufficiently long hex payloads, decodes bytes to ASCII first, and only applies direct VIN matching to non-hex text. `CapabilityDiscovery.extractVin` delegates to the same parser to avoid divergent behavior.
- The VIN regression test now asserts the exact decoded VIN from each ECU, not merely that the two results differ. CI path mapping selects the VIN audit and simulator discovery tests for these two narrowly scoped Core files.
- PR synchronize validation now compares against up to two commits before the previous head (falling back safely when history is unavailable), so a cancelled preceding run cannot silently leave the prior code changes untested.
- **Verified:** targeted VIN/simulator regression tests and all selected build/lint checks passed on the final validated PR SHA.


## CI follow-up — 2026-12-30 (VIN audit parser and simulator protocol)

- The targeted test report identified two remaining failures. The VIN audit parser's ECU-header detection required four contiguous hexadecimal characters, so correctly spaced byte responses such as `49 02 01 57 56 ...` were not separated into their individual ECU records. Header detection now accepts both spaced two-digit byte sequences and compact hexadecimal payloads.
- The simulator's Mode 09 response was also a hybrid of hexadecimal service bytes and literal ASCII VIN text. It now emits the VIN as 17 proper hexadecimal ASCII bytes, matching the actual diagnostic response format.
- The VIN audit regression asserts the exact decoded VIN from both ECU responses; simulator discovery uses the same realistic byte representation.
- Test evidence from run `52754260718`: 17 targeted tests executed, 15 passed and 2 failed (simulator VIN format and multi-ECU header grouping). Those two causes have now been corrected. The run's simulator compilation and workflow lint passed; Android app build was still running when inspected.
- **Verified:** the corrected `SimulatorPathTest` and `VinAuditTest` passed, as did the dependent app build, simulator compilation and workflow lint.


## CAN reconnect follow-up — 2026-12-30

- Implemented a monotonically increasing connection-session generation in the active Android WiCanTransport contract so rapid reconnects cannot be hidden by StateFlow conflation.
- Updated TCP, simulator, replay and Android simulator transports plus all test fakes to publish the same session contract.
- Reworked SlcanCanFrameStream to scope its parser to one connected session and discard partial frames at every session boundary/cancellation.
- Bound TCP reads to the socket instance that owns the session; reconnect generation advances only after a new socket is established.
- Added regression coverage for rapid reconnect without an observable intermediate state, ignored bytes while disconnected and automatic TCP reconnect against a local test server. CI now selects focused tests and compiles dependent modules.
- Verification pending: run Android CI, Actionlint and CodeQL on the exact commit before marking 43.2 complete.


## CI follow-up — 2026-12-30 (CAN golden fixture test corrections)

- The first exact-head run after narrowing fixture selection correctly executed only `CanGoldenFixtureTest` and `SlcanCodecTest` (12 tests), completing in under two minutes. This confirms the resource-path selector no longer launches the full Core suite.
- The run exposed stale/malformed test vectors rather than a production parser regression: the standard SLCAN sample placed the DLC incorrectly (the valid frame is `t7E84410C1AF8`); two stream tests used literal backslash-r characters instead of CR delimiters; and a synthetic standard-frame CAN ID `0x999` exceeded the 11-bit standard-ID range.
- Corrected the SLCAN sample and its CSV projection, replaced escaped text with actual CR delimiters, and changed the synthetic post-window ID to valid standard ID `0x699`. The tests still verify malformed/overflow recovery and post-window exclusion.
- Historical note: the follow-up commit corrected the remaining stream-test escaped-CR literals and chunk-boundary DLC field. CodeQL and Actionlint passed on the preceding SHA `fa547bbe30fe9df64e78d2a4eac4eeac54335624`; final exact-SHA verification is recorded below.

- Exact-head follow-up run `52838381913` executed the intended 12 tests in under two minutes but found three failures, all caused by that same malformed standard SLCAN vector (golden decode, CSV projection, and direct codec test). The DLC must follow the 3-digit ID immediately; corrected the vector consistently to `t7E84410C1AF8`. No production parser change was needed. CodeQL passed on `5749ba0b601eb939b731847974c9e6acdf681d10`; Actionlint also passed in Android CI. Re-run the targeted Core tests and aggregate gate on the corrected SHA before closing 43.3.

- Test review also aligned the post-window negative-control assertion with its corrected valid standard CAN ID (`0x699`); otherwise the assertion would have checked the obsolete out-of-range `0x999` and could not detect accidental inclusion of the actual fixture frame.

- Exact-head CI run `52843461329` on `0c5cc13c5c8811128185aa6672a7b712f9dc3694` correctly selected only the two targeted test classes (12 tests) and completed quickly, but one SLCAN golden test failed at `CanGoldenFixtureTest.kt:45`: the `extended_data` fixture contained `T18DAF1102A0102`, placing an extra `A` between DLC `2` and payload `0102`. The strict decoder was correct to reject the malformed line. Corrected the fixture to `T18DAF11020102` and documented the vector semantics in the fixture README. CodeQL passed on the failed-test SHA. The subsequent corrected exact-SHA verification is recorded below; this does not independently verify the separate implementation scope of 43.4.

- **43.3 final verification:** exact code SHA `89ff650e237ebca982a6804eb27f8fcdc5515468`. Android Core CI run `52848949594` passed; `CanGoldenFixtureTest` and `SlcanCodecTest` were selected and `:core:testDebugUnitTest` reported `BUILD SUCCESSFUL`. The aggregate `Android CI result` job passed. CodeQL run `52848949611` passed. App build, simulator compile/tests and workflow lint were correctly skipped by the change classifier because this exact diff contained only Core test/fixture/documentation changes; the workflow lint for the selector change had passed in the prior workflow-validation run. The extended-data SLCAN fixture correction is therefore verified, and 43.3 is closed. This run's changed-file set did not include the 43.4 production implementation files, so 43.4 remains separately pending exact-SHA verification.


## CI policy update — change-scoped checks and manual full validation

- Regular PR updates select validation from the changed files: changed Core test classes run directly; mapped Core production files run their corresponding regression classes and dependent compile/build checks; workflow-only, documentation-only, app-only and simulator-only changes do not trigger unrelated Core tests. Unknown Android/build paths remain conservative and select the complete relevant validation.
- A focused Core test job has a 15-minute timeout. The complete Core suite has a 35-minute timeout and runs through manual full validation or conservative path selection when required. Manual full validation runs the full Core suite, app build, simulator compile/tests, Kotlin lint and workflow lint. No scheduled full validation is configured. CodeQL and diagnostic-data validation are also event-driven/manual only; the Feature Architect proposal workflow is manual-only.
- Other upper bounds: Android app debug build 20 minutes, simulator validation 15 minutes, Kotlin lint 10 minutes, path detection 5 minutes. These are failure/stall limits, not expected durations.
- Gradle build cache is explicitly enabled on Core, app and simulator tasks. GitHub's Gradle setup action already restores/saves its dependency and task caches.
- The targeted SLCAN session test exposed a test-vector expectation typo: payload bytes `0A BB` encode as `t12320ABB`, not `t1232AABB`. Corrected the expected value; production codec behavior was correct.
- Never count skipped checks as passed. The aggregate gate remains responsible for confirming every selected job succeeded.
- Verification: pending on the resulting exact PR head; the previous targeted run selected the intended single class, executed 6 tests in under two minutes, and exposed the expected-value typo above.


## CI follow-up — 2027-01-01 (CL-003 regression fixture corrections)

- Exact tested SHA: `1e7dd5a42b7957216e4be7976efdc40ed1a63484`. CI selected the intended CAN Learning/Core regression tests; 48 tests ran and 4 assertions/fixtures failed. App debug build, Simulator compile, Kotlin lint, Actionlint/zizmor, Czech docs, diagnostic database, project audit and CodeQL passed.
- Failure review used the uploaded JUnit XML/HTML report:
  1. The differential analyzer intentionally reports both event-only and baseline-only identifiers. Tests incorrectly assumed only event-only candidates would exist, despite a separate baseline-only test requiring them. Assertions now select the relevant candidate and explicitly verify both directions.
  2. A sparse-window test incorrectly expected an empty candidate list even though its sole baseline observation correctly yields a baseline-only candidate. The test now checks the candidate and the sparse/no-event quality warnings.
  3. A standard CAN test fixture used identifier `0x999`, outside the 11-bit standard CAN range. Replaced with valid standard identifier `0x699`; production validation remains strict.
- These are test expectation/fixture corrections; no production CAN validation or analysis safeguards were relaxed. Exact-SHA CI verification remains pending.


## CI follow-up — 2027-01-01 (CL-003 event-only scorer adapter assertion)

- Exact tested SHA: `6934bf0c5e0e8b4c054b7211fd7cc589183c2215`; Android Core CI run `53069984353` failed in `CanMiningDiffTest.scorerAdapterPreservesDiffFactsAndWindowRefs` (48 tests, 1 failure). Kotlin lint, Actionlint/zizmor, app debug build, simulator compile, Czech documentation, CodeQL, diagnostic database and on-demand project audit passed. Simulator unit tests were skipped by path selection.
- Root cause: the test used an event-only CAN identifier (no baseline observation) but expected `changedBytePositions == {0}`. The differential analyzer correctly cannot claim a byte delta without a baseline payload; it reports the new payload as a novel event-only variant and leaves changed byte positions empty.
- Corrected the assertion to require an empty changed-byte set and documented why. No production code, parser validation, classifier thresholds or safety gates were changed.
- CL-003 was subsequently verified on exact PR head `06e46d239c02c2cf098c4969495283a5cff02288`; see the run evidence above. The later CL-004 work is tracked independently.


## CL-004 implementation — 2027-01-01

- Added `CanMiningEvidenceAssessment` to assess one candidate across repeated action trials and negative-control trials. It reports repeatability, timing alignment to operator action markers, negative-control hit rate, usable/excluded trial counts, quality rate, confidence band and explicit warnings.
- Evidence is excluded from confidence scoring when a capture is incomplete, has dropped frames, has timestamp regressions, or has fewer than the configured minimum sample frames. Missing action trials or negative controls yields UNKNOWN, not a fabricated confidence score.
- Added `UNKNOWN` to frame cadence classification for single-frame evidence and zero/invalid cadence. Candidate scorer assigns UNKNOWN the zero class contribution rather than treating missing cadence as MIXED.
- Added regression tests for clean repeatability, missing controls, negative-control hits, missed trials, timing misalignment, low capture quality, insufficient samples, duplicate trial IDs and invalid observation bounds.
- Classification/confidence remains descriptive evidence only. It does not infer signal semantics, causation, vehicle compatibility, verified status or executable CAN commands. No raw frame is replayed or transmitted.
- Corrected the timing-alignment regression test so the expected `2/3` score matches the two delayed candidate occurrences among three total occurrences; removed redundant null-checks flagged by Kotlin lint. No evidence thresholds or production safety gates were weakened.
- Exact code SHA `c4dc21fc660141bea7678077a0d68988ea316801` verified: Android Core CI `53122526745` SUCCESS (selected Core tests, app build, simulator compile, lint and aggregate evidence); CodeQL `53122526699` SUCCESS; diagnostic database validation `53122526719` SUCCESS; on-demand project health audit `53122526724` SUCCESS. Simulator unit tests were not selected for this diff. CL-004 is SOFTWARE VERIFIED; physical WiCAN PRO integration remains unverified.


### CL-005 implementation and exact-SHA verification — 2027-01-01

- Added `CanEventLibrary.kt`: immutable event entries, provenance model, chronological verification records, exact raw capture retention, SHA-256 integrity hash, in-memory unique-ID library, schema-versioned JSON export/import.
- Export excludes VIN by default; private archive export can explicitly include it. ECU/software identity, adapter firmware, transport, bitrate/channel, capture settings and algorithm version remain provenance fields. This component is not durable storage and is not yet wired to UI.
- Regression coverage includes round-trip preservation, default VIN omission, hash mismatch, unsupported schema, duplicate IDs, chronological history and library lookup.
- Exact code SHA `cc2f5dbf669bc2a92c7c803ac602950948644fc6`: Android Core CI `53140219777` PASS (Core unit tests, Kotlin lint, Actionlint, Czech docs, Android app debug build, simulator compile/tests); CodeQL `53140219673` PASS; diagnostic database validation `53140219665` PASS; on-demand project health audit `53140219658` PASS.
- Physical WiCAN PRO validation and durable storage/UI integration remain open. No executable-command authorization is implied.
