# WiCAN PRO SLCAN transmit protocol baseline

Status: **protocol reference and isolated session-state foundation**. This document does
not certify a physical adapter, firmware build, vehicle bus or vehicle command.

## Primary evidence

- Upstream WiCAN firmware repository: https://github.com/meatpiHQ/wican-fw
- Inspected upstream source revision: `b44b3998f4ebf7c4b4eeb8ad12df75738de67c10`
- Source files: `main/slcan.c`, `main/slcan.h`, `main/main.c`
- Current WiCAN PRO documentation: https://docs.meatpi.com/wican-pro/
- Current documentation distinguishes stable firmware 4.52 from beta firmware 6.0.0.
  Do not assume the old SLCAN implementation and the 6.x API/configuration are identical.

## Protocol facts established by the inspected firmware source

- SLCAN commands are CR-terminated ASCII.
- `O\r` opens the CAN channel in normal mode; the firmware clears silent mode and enables CAN.
- `C\r` closes/disables the CAN channel.
- `t` / `T` encode standard / extended data frames; `r` / `R` encode remote frames.
- The firmware sends a CR acknowledgement after a completed command. A frame command reaches
  `can_send` only after its complete CR-terminated frame has been parsed.
- `L\r` enables silent/listen-only mode and is not a transmit-capable open command.

The upstream parser source is a protocol reference, not a guarantee that every WiCAN PRO
firmware revision has identical behavior. The exact device identity, firmware build, configured
SLCAN endpoint, bus/channel and bitrate must be discovered and checked before any integration.

## Implemented software foundation

`SlcanTxSession` is an internal, transport-agnostic protocol state machine. It:

- requires an acknowledged `O\r` before a data frame can be sent;
- rejects remote frames in the controlled data-frame path;
- serializes open/send/close operations;
- faults closed after an unsuccessful or uncertain acknowledgement;
- never retries a frame after an uncertain result;
- permits reset only after the underlying channel reports disconnected.

Unit tests use a fake command channel. They prove command ordering and fail-closed state
transitions; they do **not** prove TCP transport behavior or physical CAN transmission.

## Explicit non-goals / remaining gates

- `SlcanTxSession` and `TcpSlcanTxCommandChannel` are not wired to the Android UI, automation runtime or a production vehicle provider.
- No raw CAN replay, mined-candidate execution, or unverified vehicle command is enabled.
- No Tesla-specific command definition is included.
- A future provider must resolve opaque verified semantic commands through a reviewed
  vehicle/build-scoped registry and enforce opt-in, action confirmation, preconditions,
  authorization expiry, bounded rate/burst, read-back and audit.
- Implemented: `TcpSlcanTxCommandChannel` provides a dedicated TCP socket for `SlcanTxSession`, accepts only `O`, `C` and validated non-remote classic-CAN data-frame commands, and requires the inspected firmware's single-CR acknowledgement. It closes the channel after timeout, malformed acknowledgement, EOF or I/O uncertainty and never retries. It does not share the ELM327/RX reader socket and is not wired to automation or a live-vehicle provider.
- Local TCP loopback tests verify command framing, ACK handling, invalid/remote-frame rejection, timeout and no-retry behavior. They are software tests, not evidence from a physical WiCAN PRO.
- Before a vehicle test: identify the exact WiCAN PRO hardware revision, firmware/configuration, SLCAN endpoint, bus/channel and bitrate; then verify RX/TX on an isolated physical bench.
- Physical vehicle validation remains a separate supervised gate. A real-vehicle write must never be the first test.

## Verification levels

1. Unit tests: `SlcanTxSession` and `TcpSlcanTxCommandChannel` verified against a local TCP loopback server.
2. Physical WiCAN PRO bench integration: not yet tested; exact hardware/firmware and endpoint configuration still need confirmation.
3. Physical vehicle validation: not yet tested.
