# C-Flare Nexus — multi-server web control plane

This is the security and deployment specification for a future hosted C-Flare Nexus service. It is not a claim that a cloud backend or public website is currently shipped or deployed.

## Components

1. **Local C-Flare agent** — owns all anti-cheat state and enforcement. It remains fully operational without an internet connection.
2. **Nexus API/control plane** — account enrollment, per-server credentials, tenant-scoped data, role-based access, audit log, rate limits, request expiry, idempotency, and revocation.
3. **Web dashboard** — fleet overview, server health, Shield reports, player directory, replay metadata/downloads, pack health, and validated configuration management.

## Transport and security

- Each server makes an outbound TLS connection; do not expose RCON or an unauthenticated admin port.
- Use distinct revocable credentials per server and short-lived browser sessions.
- Enforce tenant isolation in every database query and object-storage key.
- Remote command envelopes must include `serverId`, `requestId`, `issuedAt`, `expiresAt`, `actorId`, `action`, and typed `payload`.
- Reject expired, duplicate, unknown, oversized, or unauthorized commands.
- Never accept arbitrary shell, Java, SQL, filesystem paths, URLs, or raw config fragments from the browser.
- Validate settings against an allow-listed schema and apply them transactionally with rollback.
- Every remote change needs an append-only audit record and server-side permission check.
- Keep punishment controls disabled until they have explicit per-action authorization, confirmation, and audit policies.

## Current implementation boundary

Update 41 ships the Paper/Bukkit in-game inventory menu and the local read-only Replay Vault. It does not ship a public multi-tenant website, hosted API, account provider, database, TLS endpoint, billing, or remote command bridge. A static mockup or a public unauthenticated `HttpServer` would not be a safe substitute for that infrastructure.
