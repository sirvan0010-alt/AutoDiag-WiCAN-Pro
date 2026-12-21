# Button device configuration protocol

Status: architecture specification only. No physical button SKU, BLE firmware, or USB descriptor has been selected or tested.

## Security goals

- Configuration changes must not require reflashing the button firmware.
- The device stores semantic gestures and profile metadata only. It never stores CAN identifiers, CAN payload bytes, ELM commands, UDS requests, scripts, URLs, or arbitrary executable strings.
- Every action ID is resolved by the app's versioned ActionRegistry. Unknown, unsupported, or unverified action IDs are rejected.
- BLE and USB configuration use the same versioned profile document and validation rules.
- A failed or interrupted update must leave the previously active profile intact.
- A successful write is not trusted until the device's read-back profile hash matches the expected SHA-256.

## Versioned profile document

The current core schema is profile schema version 1:
- deviceId
- profileId
- displayName
- revision
- mappings: semantic ButtonGesture -> registered actionId

The canonical encoding is produced by ButtonProfileCodec. Its SHA-256 hash is used for transaction identity and read-back verification. A device firmware must reject unsupported schema versions rather than silently dropping fields.

## BLE configuration transport

The exact service and characteristic UUIDs are intentionally not assigned until a real MCU and firmware are selected.

Required BLE properties:
- BLE Secure Connections with authenticated pairing (MITM protection) and bonding.
- User-visible six-digit passkey confirmation where the hardware supports it.
- Android verifies the bonded peer identity against the user's allowlist before accepting events or configuration writes.
- One active configuration owner at a time; a second client cannot modify a profile while a transaction is open.
- Configuration writes use GATT Write With Response. Notifications are reserved for semantic button events and transaction status.
- The Android adapter must not treat a device name or advertised service UUID alone as authentication.

### Configuration transaction

1. BEGIN_CONFIG: transactionId, deviceId, expectedRevision, nextRevision, schemaVersion, canonicalProfileSha256, totalLength.
2. WRITE_PROFILE_CHUNK: transactionId, monotonically increasing chunkIndex, offset, bytes, chunk CRC. The receiver rejects gaps, overlap, out-of-range offsets, duplicate chunks with different bytes, and writes for another transaction.
3. VERIFY_PROFILE: receiver validates the full document, schema, action IDs (against the app-provided approved profile), total length and SHA-256.
4. COMMIT_CONFIG: atomically switch the active profile only after verification. Retain the previous profile until the new profile is read back.
5. READ_BACK: device returns schemaVersion, revision, and canonical SHA-256. The app marks the profile synchronized only on exact match.
6. ROLLBACK_CONFIG: if read-back fails or the app disconnects before commit confirmation, restore the previous active profile. A repeated transactionId is idempotent and cannot apply the profile twice.

The device must expose a durable transaction state so a power loss can be recovered deterministically. It must not report COMMITTED before the profile is durable.

## Button event envelope

A BLE event carries only:
- schemaVersion
- deviceId
- eventId
- monotonicCounter
- profileId and profileRevision
- semantic gesture (SINGLE_PRESS, DOUBLE_PRESS, LONG_PRESS, RELEASE)
- device timestamp or uptime marker

The app rejects unknown devices, profile revision mismatches, duplicate event IDs, non-increasing counters, malformed timestamps and stale/future events. Device counters and event IDs must survive reconnects and app restarts. The current core contains an in-memory guard and a persistent-store interface; durable Android storage and device-side counter persistence are still pending.

## USB-C PC configuration

USB-C configuration is a transport option, not a firmware update mechanism. It must not require reflashing to edit profiles.

Before selecting a device, verify:
- USB data capability (not charge-only wiring);
- actual MCU USB peripheral and supported class (CDC ACM is preferred for a simple framed protocol);
- stable USB VID/PID and serial/device identity;
- power behavior and safe disconnect recovery;
- signed firmware/update process is separate from profile configuration.

If CDC ACM is available, use the same BEGIN/CHUNK/VERIFY/COMMIT/READ_BACK/ROLLBACK transaction as BLE, framed with length, message type, transactionId and CRC. Do not invent a serial protocol until the selected board and its USB descriptors are inspected.

## PC/mobile editor contract

The editor works on a profile draft:
- validates every gesture mapping against ActionRegistry;
- shows provider and action availability;
- rejects raw commands, arbitrary strings and unsupported actions;
- previews the canonical profile hash;
- writes transactionally;
- reads the profile back and compares hashes;
- offers rollback only while the previous revision is retained;
- stores a local audit record with device identity, profile revision, hash, time, and result.

The editor does not make an unavailable vehicle action available. Tesla Fleet API authorization, virtual-key pairing, and CAN evidence gates remain independent.

## Hardware-selection gate

Do not buy or implement against a guessed module. A candidate is acceptable only after its exact SKU/datasheet and sample board confirm BLE, USB data, secure pairing options, nonvolatile storage, firmware update path, and power requirements. If authenticated BLE bonding or reliable profile persistence is not supported, reject that candidate for vehicle-control use.
