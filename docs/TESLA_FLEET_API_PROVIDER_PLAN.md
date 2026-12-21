# Tesla Fleet API provider plan

Status: researched and designed; no credentials, application registration, domain, virtual key, proxy instance, or live vehicle command have been configured.

## Recommended architecture

Use the official Tesla Vehicle Command SDK / HTTP proxy as a separate provider. The Android app must not contain the Tesla client secret or the vehicle-command private key.

Preferred flow:

1. Register a Tesla third-party application and its public-key domain.
2. Run the official Tesla Vehicle Command Proxy on a trusted server controlled by the owner (home server or a secured cloud host).
3. Keep the P-256 command private key and OAuth refresh token on that server, protected by its OS key store/secret store and restrictive filesystem permissions.
4. The Android app authenticates to the owner's proxy over HTTPS using a separate app-level credential. Do not expose the proxy unauthenticated to the internet.
5. The proxy uses the user's Tesla OAuth access token and signs vehicle commands with the enrolled virtual key.
6. The app verifies the command result and then performs a fresh state read-back before marking an action complete.

A local-only proxy is possible for home-network use, but remote use requires a properly secured reachable endpoint and TLS certificate. Do not expose the Tesla proxy directly to the public internet without access control.

## Tesla authorization prerequisites

- Third-party OAuth authorization uses authorization-code flow and an application client ID.
- The documented token exchange requires a client secret. This exchange belongs on a trusted backend, not in an APK.
- Request only needed scopes: openid, offline_access, vehicle_device_data and vehicle_cmds. Add other scopes only for features that need them.
- Refresh tokens are single-use; the newly returned refresh token must be persisted atomically. Tesla documents a short recovery window for a recently used refresh token.
- Czechia is supported in the Europe region. Use the European Fleet API base URL.
- The application's public key must be hosted at the registered domain's required .well-known path. The user must approve virtual-key enrollment in the Tesla app/vehicle.

## Rear trunk command: unresolved semantics

Tesla's official vehicle-command endpoint documents actuate_trunk for selecting front or rear trunk. The high-level endpoint description does not establish a safe explicit close-vs-open parameter or a reliable state-dependent toggle contract.

Therefore:
- Do not infer close semantics from the endpoint name.
- Do not retry an uncertain actuation automatically.
- Before enabling rear-trunk automation, inspect the current official Vehicle Command SDK/proxy implementation and exact command schema, then verify on the user's vehicle with explicit operator confirmation.
- Read current vehicle state immediately before the action; require Park and a fresh rear-trunk-open state.
- After sending, read state again and confirm the trunk is closed. If the command result or read-back is ambiguous, stop and ask for operator intervention.
- The workflow's 5/10/15-second delay is only a cancellable timer. It is not permission to close. All preconditions must be re-evaluated at the end of the timer.

## Provider contract in AutoDiag

The Android core exposes a provider-neutral ActionRegistry. The Tesla rear-trunk action remains unavailable until all of these are true:
- backend proxy endpoint is configured and TLS-verified;
- OAuth token is valid and required scopes are present;
- virtual key is paired to the exact vehicle;
- vehicle VIN/model and region are confirmed;
- command semantics and required request body are pinned to an official SDK revision;
- precondition and read-back signals are implemented and freshness-tested;
- audit and cancellation semantics are tested;
- explicit user confirmation is enforced by the action router.

The app must not fall back silently from Tesla Fleet API to CAN. If the Fleet provider is unavailable, the action is unavailable unless a separate provider has its own verified implementation.

## Official sources

- Authentication and third-party token flow: https://developer.tesla.com/docs/fleet-api/authentication/overview
- Third-party token exchange and refresh behavior: https://developer.tesla.com/docs/fleet-api/authentication/third-party-tokens
- Vehicle command endpoint list: https://developer.tesla.com/docs/fleet-api/endpoints/vehicle-commands
- Virtual key developer guide: https://developer.tesla.com/docs/fleet-api/virtual-keys/developer-guide
- Region and country support: https://developer.tesla.com/docs/fleet-api/getting-started/regions-countries
- Official Tesla Vehicle Command SDK and proxy: https://github.com/teslamotors/vehicle-command
