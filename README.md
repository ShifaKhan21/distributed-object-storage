<div align="center">
  <img src="docs/assets/vaultora-logo.svg" alt="Vaultora logo" width="64" height="64" />
  <h1>Vaultora</h1>
  <p><strong>A self-hosted object storage application with resumable multipart uploads, versioning, secure sharing, and SHA-256 integrity verification.</strong></p>

  <p>
    <img src="https://img.shields.io/badge/Java-21%20LTS-0f766e?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21 LTS" />
    <img src="https://img.shields.io/badge/Spring%20Boot-4.2.1-0f766e?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 4.2.1" />
    <img src="https://img.shields.io/badge/PostgreSQL-17.12-27272a?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL 17.12" />
    <img src="https://img.shields.io/badge/React-19.3.1-27272a?style=flat-square&logo=react&logoColor=61dafb" alt="React 19.3.1" />
    <img src="https://img.shields.io/badge/TypeScript-5.9.3-27272a?style=flat-square&logo=typescript&logoColor=3178c6" alt="TypeScript 5.9.3" />
    <img src="https://img.shields.io/badge/License-MIT-3f3f46?style=flat-square" alt="MIT License" />
  </p>

  <p>
    <a href="#overview">Overview</a> ·
    <a href="#screenshots">Screenshots</a> ·
    <a href="#features">Features</a> ·
    <a href="#architecture">Architecture</a> ·
    <a href="#engineering-decisions">Engineering Decisions</a> ·
    <a href="#quick-start">Quick Start</a> ·
    <a href="#verification">Verification</a> ·
    <a href="#documentation">Docs</a>
  </p>
</div>

<p align="center">
  <img src="docs/assets/dashboard-dark.png" alt="Vaultora populated My Files dashboard in the Deep Burgundy and Porcelain Blush theme" width="100%" />
</p>

---

## Overview

Vaultora is a full-stack, S3-inspired object storage **application layer** built on top of an S3-compatible storage engine (**SeaweedFS**). It does not re-implement a distributed blob engine or claim to be a drop-in replacement for Amazon S3. Instead, it focuses on the reliability, security, and metadata problems that sit above raw object storage:

- **Separating metadata from object bytes:** Relational state—accounts, server-side sessions, version history, atomic quota accounting, sharing hashes, and durable job queues—lives in PostgreSQL. Immutable binary payloads live in private object storage under generated UUID keys, never user-supplied filenames.
- **Resumable multipart transfers:** Large files (`> 100 MiB` up to `1 GiB`) split into `8 MiB` parts that can pause, survive network interruptions, verify existing uploaded parts against provider state, and resume without re-uploading accepted chunks.
- **End-to-end integrity verification:** Simple uploads stream through inline SHA-256 verification. Direct multipart uploads stay hidden behind a `PENDING_VERIFICATION` state until a background worker reads back the assembled object and verifies its SHA-256 digest.
- **Safe concurrency and partial-failure recovery:** External object storage does not participate in PostgreSQL transactions. Vaultora coordinates short database transactions around streaming I/O, reserves quota upfront, uses leases and fencing tokens for background workers, and only releases quota after confirming physical deletion or absence.
- **Modular monolith architecture:** Built as a single deployable Spring Boot application organized into cohesive feature packages (`identity`, `quota`, `file`, `upload`, `sharing`, `activity`, `admin`, `job`, `storage`), keeping local ACID transactions simple while avoiding premature microservice complexity.

---

## Screenshots

All screenshots below were captured via headless Chromium against the packaged Nginx Docker deployment using disposable accounts and real stored files (no mock data, no raw share tokens, no signed URLs, and no personal emails).

<details open>
  <summary><strong>Grid view &amp; resumable multipart upload manager</strong></summary>
  <br />
  <p align="center">
    <img src="docs/assets/grid-view.png" alt="Vaultora Grid View with real image preview" width="49%" />
    <img src="docs/assets/upload-manager.png" alt="Vaultora multipart upload manager showing a real 105 MiB upload paused at 4 of 14 parts" width="49%" />
  </p>
</details>

<details>
  <summary><strong>Version history &amp; secure share link dialog</strong></summary>
  <br />
  <p align="center">
    <img src="docs/assets/version-history.png" alt="Version history drawer showing v2 Current and v1 Superseded with SHA-256 digests" width="49%" />
    <img src="docs/assets/share-dialog.png" alt="Share link creation dialog before generating a one-time URL" width="49%" />
  </p>
</details>

<details>
  <summary><strong>Recycle bin, personal activity &amp; mobile layout</strong></summary>
  <br />
  <p align="center">
    <img src="docs/assets/recycle-bin.png" alt="Recycle Bin displaying a soft-deleted file with 7-day retention" width="49%" />
    <img src="docs/assets/activity.png" alt="My Activity page showing real upload, download, and deletion events" width="49%" />
  </p>
  <p align="center">
    <img src="docs/assets/mobile-files.png" alt="Vaultora mobile responsive layout at 390x844" width="280" />
  </p>
</details>

> *Note:* Admin analytics dashboard screenshots are intentionally omitted because no `ADMIN_BOOTSTRAP_EMAIL` is enabled in the local verification environment and existing personal accounts are never promoted for screenshots.

---

## Features

| Area | Status | Notes |
| :--- | :---: | :--- |
| Authentication & RBAC | Completed | Server-side PostgreSQL sessions (`Spring Session JDBC`), Argon2id hashing, CSRF protection, `USER`/`ADMIN` roles, atomic login rate limiting, opt-in `ADMIN_BOOTSTRAP_EMAIL` |
| Object storage adapter | Completed | Segregated ports (`ObjectStoragePort`, `MultipartStoragePort`, `StorageUrlSigner`) isolating AWS SDK v2 inside `storage` |
| Simple uploads & streaming downloads | Completed | Bounded-memory raw binary streaming up to `100 MiB`, `X-Expected-File-Size` header, magic-byte sniffing, duplicate filename policies (`KEEP_BOTH`, `NEW_VERSION`, cancel) |
| Multipart & resumable uploads | Completed | Auto-routed `> 100 MiB`–`1 GiB`, `8 MiB` `File.slice()` chunks, Web Worker streaming SHA-256 (`@noble/hashes`), pause/resume/cancel, reselect verification |
| Direct pre-signed transfers | Completed | Local `S3Presigner` signing against separate `S3_PUBLIC_ENDPOINT`, isolated `storageClient` (`withCredentials: false`), strict private-bucket CORS (no `*`), proxied fallback |
| SHA-256 integrity verification | Completed | Inline digest verification on simple uploads; durable background `UPLOAD_VERIFICATION` worker on completed multipart uploads before visibility |
| File versioning | Completed | Up to `5` retained versions per file, immutable object keys, restore-as-new-version copy, optimistic `ETag`/`If-Match` (`412` on conflict) |
| Secure revocable sharing | Completed | 256-bit `SecureRandom` tokens, SHA-256 hash stored only, one-time URL display (`Cache-Control: no-store`), pinned to immutable version, IP rate-limited, instant revocation (`410 Gone`) |
| Recycle bin & retention | Completed | Soft delete with 7-day retention, automatic rename suffix on restore collision, idempotent permanent delete (`202 Accepted`) |
| Quota management | Completed | `2 GiB` default per user, atomic pessimistic row-locked reservations, separate committed/reserved/pending-cleanup accounting |
| Durable background cleanup | Completed | PostgreSQL `FOR UPDATE SKIP LOCKED` workers (`ObjectCleanupWorker`, `MultipartVerificationWorker`, `MultipartExpiryWorker`) with leases, fencing tokens, and retry exhaustion recovery |
| Personal & admin analytics | Completed | Genuine event tracking (`activity_events`), owner-scoped `My Activity`, read-only `ADMIN` SQL aggregations with lazy-loaded Recharts console (no file-content access for admins) |
| Single-server Docker deployment | Completed | Multi-stage non-root Dockerfiles, isolated `compose.deploy.yaml`, unprivileged Nginx + SigV4 S3 gateway, optional `compose.https.yaml` TLS overlay |
| Password recovery email / MFA | Deferred | Schema table (`recovery_tokens`) exists; SMTP delivery and MFA are not implemented yet |
| Distributed rate limiting / HA | Deferred | Current `InMemoryRateLimiter` is single-JVM; multi-node clustering is out of scope for v0.1 |

---

## Architecture

### High-Level Architecture

Control-plane requests (authentication, metadata, quotas, URL signing, sharing rules) stay separate from object byte transfers. Signed browser transfers bypass the Spring Boot JVM and route through a locked-down Nginx S3 gateway that preserves `Host`, path, and query parameters for SigV4 validation.

```mermaid
flowchart LR
    Browser["Browser (React 19 SPA)"]

    subgraph Edge["Unprivileged Nginx Edge Proxy"]
        AppProxy["App & API Proxy\n(:8088 local / :443 prod)"]
        S3Gateway["S3 Gateway\n(:8334 local / separate TLS host)\nGET / PUT / HEAD / OPTIONS only"]
    end

    subgraph Internal["Private Docker Networks"]
        Backend["Spring Boot 4 API\n(Java 21 Modular Monolith)\n+ Local S3Presigner"]
        Workers["Background Workers\nCleanup · Verify · Expiry"]
        PG[("PostgreSQL 17.12\nMetadata · Sessions\nQuotas · Jobs")]
        S3[("SeaweedFS 4.58\nPrivate S3 Bucket\nImmutable UUID Keys")]
    end

    Browser -->|"SPA, Auth, Metadata,\nURL Signing, Proxied Fallback"| AppProxy
    AppProxy -->|"HTTP/1.1 streaming\n(no request buffering on uploads)"| Backend
    Browser -->|"Direct Signed GET / PUT\n(no cookies, no CSRF)"| S3Gateway
    S3Gateway -->|"Preserves Host, URI & query\nfor SigV4 verification"| S3
    Backend -->|"ACID Tx, Locks,\nSession JDBC"| PG
    Backend -->|"Internal S3 API\n(proxied I/O & lifecycle)"| S3
    Workers -->|"SKIP LOCKED\nleases + fencing"| PG
    Workers -->|"Read-back verify\n& confirmed deletes"| S3
```

### Multipart Upload & Resume Sequence

```mermaid
sequenceDiagram
    actor User
    participant UI as Browser + Web Worker
    participant API as Spring Boot API
    participant DB as PostgreSQL
    participant S3 as SeaweedFS (via S3 Gateway)

    User->>UI: Select file (> 100 MiB)
    UI->>UI: Stream SHA-256 in 4 MiB slices
    UI->>API: POST /api/v1/uploads/multipart (Idempotency-Key)
    API->>DB: Reserve full quota atomically & create session
    API-->>UI: 201 Created (uploadId, partSizeBytes)

    loop Each missing part (parallel=2)
        UI->>API: POST .../parts/{n}/presign (partSha256)
        API-->>UI: Short-lived signed PUT URL (no-store)
        UI->>S3: PUT part bytes (direct, no cookies)
        S3-->>UI: 200 OK (ETag)
        UI->>API: POST .../parts/{n}/confirm (etag, partSha256)
        API->>S3: Reconcile via ListParts
        API->>DB: Record confirmed part manifest
    end

    Note over UI,API: On pause or interruption, UI re-verifies file size + SHA-256<br/>and resumes only missing parts.

    UI->>API: POST .../complete
    API->>S3: Verify manifest vs ListParts & CompleteMultipartUpload
    API->>DB: PENDING_VERIFICATION + enqueue UPLOAD_VERIFICATION
    API-->>UI: 202 Accepted (file stays hidden)

    API->>S3: Background worker streams object & verifies full SHA-256
    API->>DB: Activate version, convert quota, mark COMPLETED
```

### File Lifecycle

```mermaid
stateDiagram-v2
    [*] --> Active: Upload verified / finalized
    Active --> Active: Rename metadata / upload new version
    Active --> SoftDeleted: Delete (7-day retention)
    SoftDeleted --> Active: Restore (auto-suffix on name collision)
    SoftDeleted --> PendingCleanup: Manual permanent delete or retention expired
    Active --> PendingCleanup: Oldest historical version pruned (> 5)
    PendingCleanup --> Purged: Worker confirms S3 delete/absence & releases quota once
    Purged --> [*]
```

---

## Engineering Decisions

| Concern | Problem | Chosen Approach | Trade-off |
| :--- | :--- | :--- | :--- |
| Metadata vs. blobs | Storing large files in SQL bloats backups and I/O | PostgreSQL for metadata; private S3-compatible bucket for bytes | Must handle partial failures between DB and storage explicitly |
| Architecture style | Microservices add sagas and ops overhead at modest scale | Modular monolith with package-private feature boundaries | Shared deployment unit; easier local ACID transactions |
| Storage abstraction | Coupling business logic to AWS SDK v2 leaks vendor types | Segregated `ObjectStoragePort`, `MultipartStoragePort`, `StorageUrlSigner` | Small adapter layer in exchange for mockability and portability |
| Streaming transfers | Buffering uploads in memory or `/tmp` risks OOMs | Bounded-memory streams, `proxy_request_buffering off`, Web Worker hashing | Requires explicit `X-Expected-File-Size` and byte-counting guards |
| Quota concurrency | Parallel uploads race past available space | Pessimistic `FOR NO KEY UPDATE` lock on `storage_quotas` row | Brief per-user serialization; prevents over-allocation and retry storms |
| File concurrency | Concurrent renames or version uploads silently overwrite | Optimistic `@Version` (`ETag`/`If-Match`) plus `FOR NO KEY UPDATE` version allocation | Clients handle `412 Precondition Failed` on stale updates |
| Upload retries | Network timeouts cause duplicate files or mismatched replays | Per-user `Idempotency-Key` paired with deterministic `request_fingerprint` | Clients generate keys; mismatched reuse returns `409` |
| Object identity | User filenames collide, leak paths, or break immutability | Generated UUID keys; original filenames stored as metadata only | Requires DB lookup to map display names to object keys |
| Version retention | Unbounded history drives runaway storage costs | Max `5` retained versions; restore copies to a new immutable key | Pruning runs only after replacement succeeds and is verified |
| Crash recovery | Slow uploads vs. abandoned workers collide | Leases, heartbeats, monotonic fencing tokens, conditional updates | Extra state columns; prevents stale workers from corrupting data |
| Background jobs | Adding Kafka or Redis raises single-server ops cost | PostgreSQL-backed `background_jobs` with `SKIP LOCKED` | Polling latency (`5–10 s`); atomic enqueue with business state |
| Authentication | JWT revocation is complex for instant logout/disablement | PostgreSQL `Spring Session JDBC` with `HttpOnly; SameSite=Lax` cookies | `1` indexed session lookup per request; instant revocation |
| Data-plane routing | Proxying every byte doubles app-server bandwidth | Direct pre-signed `GET`/`PUT` via separate origin; proxied fallback | Requires separate CORS-configured public endpoint; shares stay proxied |
| Content integrity | Multipart ETags are composite hashes, not whole-file digests | Client + server SHA-256 checks and background read-back verification | Extra read pass after multipart assembly before file visibility |

---

## Technology Stack

Versions verified directly from `backend/pom.xml`, `frontend/package.json`, `compose.deploy.yaml`, and resolved build artifacts:

| Layer | Technologies & Verified Versions |
| :--- | :--- |
| **Backend** | Java `21` LTS (Eclipse Temurin), Spring Boot `4.2.1`, Spring Security `7.2.1`, Spring Session JDBC `4.2.0`, Spring Data JPA / Hibernate `7.4.18.Final`, Flyway `12.11.0`, Maven Wrapper (`3.9.16`), AWS SDK for Java v2 `2.61.4` (`s3`, `apache5-client`), BouncyCastle `1.87` (Argon2id) |
| **Frontend** | React `19.3.1`, TypeScript `5.9.3`, Vite `8.4.4`, Tailwind CSS `4.3.5`, Radix UI primitives, TanStack Query `5.108.9`, Axios `1.22.0`, Recharts `3.11.3`, `@noble/hashes` `2.5.1`, Sonner `2.0.8`, Lucide React `1.94.0` |
| **Database** | PostgreSQL `17.12-alpine` (`V1`–`V11` Flyway migrations) |
| **Object Storage** | SeaweedFS `4.58` (private S3-compatible bucket) |
| **Infrastructure** | Docker, Docker Compose (`compose.yaml`, `compose.deploy.yaml`, `compose.https.yaml`), `nginx/nginx-unprivileged:1.30.9-alpine`, `node:24.24.0-alpine` (build stage) |
| **Testing** | JUnit Jupiter `6.1.3`, Mockito, Testcontainers `2.0.5` (PostgreSQL + SeaweedFS), isolated Playwright Chromium for E2E/visual verification |

---

## Quick Start

The fastest way to run the full packaged application is with the isolated Docker Compose deployment (`compose.deploy.yaml`), which does not conflict with local development ports or volumes.

### Prerequisites

- Docker Engine with Docker Compose (on Windows: Docker Desktop with WSL 2 Linux containers enabled).
- PowerShell 5.1+ / 7+ (Windows) or a POSIX shell (Linux/macOS).

### 1. Create Environment Configuration

Copy the sanitized template to `.env.deploy` (ignored by Git — never commit it):

**Windows PowerShell:**

```powershell
Copy-Item .env.deploy.example .env.deploy
```

**macOS / Linux:**

```bash
cp .env.deploy.example .env.deploy
```

### 2. Generate Unique Credentials

Generate strong random values locally and paste them into `POSTGRES_PASSWORD`, `S3_ACCESS_KEY`, and `S3_SECRET_KEY` inside `.env.deploy` (do not keep placeholder strings):

**Windows PowerShell:**

```powershell
function New-RandomHex([int]$Bytes = 24) {
    $buf = New-Object byte[] $Bytes
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($buf)
    ($buf | ForEach-Object { $_.ToString("x2") }) -join ""
}

"POSTGRES_PASSWORD=$(New-RandomHex 24)"
"S3_ACCESS_KEY=$(New-RandomHex 16)"
"S3_SECRET_KEY=$(New-RandomHex 32)"
```

**macOS / Linux:**

```bash
echo "POSTGRES_PASSWORD=$(openssl rand -hex 24)"
echo "S3_ACCESS_KEY=$(openssl rand -hex 16)"
echo "S3_SECRET_KEY=$(openssl rand -hex 32)"
```

The default template binds strictly to loopback (`127.0.0.1:8088` for the app, `127.0.0.1:8334` for the S3 gateway) with `SESSION_COOKIE_SECURE=false` for local HTTP verification only. PostgreSQL and SeaweedFS expose **no** host ports.

### 3. Build, Start & Verify Health

```bash
docker compose -f compose.deploy.yaml --env-file .env.deploy config --quiet
docker compose -f compose.deploy.yaml --env-file .env.deploy up -d --build
docker compose -f compose.deploy.yaml --env-file .env.deploy ps
```

Check the Nginx liveness endpoint and open the application:

- **Application URL:** `http://127.0.0.1:8088` (register a new account from `/register`)
- **Edge liveness check:** `curl http://127.0.0.1:8088/healthz` → `ok`
- **Safe shutdown (preserves data volumes):** `docker compose -f compose.deploy.yaml --env-file .env.deploy down` *(do not pass `-v` unless intentionally wiping volumes)*

For TLS/HTTPS overlay setup (`compose.https.yaml`), admin provisioning, troubleshooting, and backup/restore commands, see [docs/07-deployment.md](docs/07-deployment.md).

---

## Verification

All checks below were run locally on **December 20, 2026** against the packaged Docker stack and isolated Testcontainers environments. **Localhost results are single-host functional checks, not production throughput or SLA guarantees.**

- **Backend automated suite:** `305 / 305` tests passing via `./mvnw -B clean verify` (Eclipse Temurin JDK `21.0.13.1`, `0` failures, `0` errors, `0` skipped), covering PostgreSQL constraints, locking, Flyway `V1`–`V11`, Auth/RBAC/CSRF, versioning, sharing, cleanup lease recovery, SeaweedFS S3 compatibility, multipart uploads, and pre-signed URLs.
- **Frontend checks:** `npm run typecheck`, `npm run lint` (`0` errors/warnings), and `npm run build` (`vite build`, zero hardcoded dev URLs inside packaged static assets).
- **Packaged Nginx browser verification (Playwright Chromium on `http://127.0.0.1:8088`):** Passed SPA deep-route refresh, registration/login with CSRF and session cookies, proxied upload, direct signed download with SHA-256 verification, rename, versioning, share creation and post-revoke `410 Gone`, recycle bin restore, non-admin `/admin` blocking, and `0` CSP violations.
- **Direct `105 MiB` multipart transfer:** `14` parts uploaded directly through the Nginx S3 gateway (`:8334`) with `network_bytes_transferred = 0` on the backend JVM, CORS preflight allowed (`200`) for the app origin and rejected (`403`) for an untrusted origin, background `UPLOAD_VERIFICATION` `SUCCEEDED`, and streaming download SHA-256 verified byte-for-byte.
- **Pause/resume verification:** Real `105 MiB` browser upload paused mid-transfer at `32.0 MiB / 105 MiB` (`4/14` parts) and confirmed server-side resumable state.
- **Persistence & log safety across container restarts:** After restarting `postgres`, `seaweedfs`, and `backend` (and recreating `nginx`), login succeeded, both persisted files (`deploy-doc.txt` v2 and `105 MiB` multipart file) matched expected SHA-256 digests, quota reconciled exactly (`110,100,522` bytes committed, `0` reserved), and Nginx access logs redacted both public share tokens (`/api/v1/public/shares/REDACTED`) and query strings (`X-Amz-Signature` absent).
- **Observed idle container memory (`docker stats --no-stream`):** Nginx `14.01 MiB`, backend JVM `396 MiB`, PostgreSQL `28.34 MiB`, SeaweedFS `186.3 MiB` (`~625 MiB` total idle).

### Running Tests Locally

No GitHub Actions CI/CD workflow is configured in this repository yet. Run verification manually:

```bash
# Backend (requires JDK 21 and Docker running for Testcontainers)
cd backend
./mvnw -B clean verify          # Windows PowerShell: .\mvnw.cmd -B clean verify

# Frontend
cd frontend
npm ci
npm run typecheck && npm run lint && npm run build
```

---

## Documentation

| Document | Scope |
| :--- | :--- |
| [01-requirements.md](docs/01-requirements.md) | Problem statement, business rules, non-functional requirements, edge cases |
| [02-capacity-estimation.md](docs/02-capacity-estimation.md) | Hypothetical traffic, storage, database, and bandwidth modeling |
| [03-hld.md](docs/03-hld.md) | High-level system architecture and module boundaries |
| [hld/01-core-file-flows.md](docs/hld/01-core-file-flows.md) | Simple uploads, downloads, leases, and crash recovery |
| [hld/02-multipart-uploads.md](docs/hld/02-multipart-uploads.md) | Multipart/resumable design, manifests, retries, and verification |
| [hld/03-security-sharing.md](docs/hld/03-security-sharing.md) | Authentication, sessions, CSRF, RBAC, and revocable sharing |
| [hld/04-file-lifecycle.md](docs/hld/04-file-lifecycle.md) | Versioning, recycle bin, quota accounting, and safe cleanup gates |
| [hld/05-reliability-deployment.md](docs/hld/05-reliability-deployment.md) | Reliability, backups, monitoring, and deployment topology |
| [04-database-design.md](docs/04-database-design.md) | Conceptual and physical PostgreSQL schema design |
| [05-low-level-design.md](docs/05-low-level-design.md) | Package structure, interfaces, and transaction coordination |
| [06-api-contracts.md](docs/06-api-contracts.md) | REST API contracts, headers, idempotency, and error format |
| [07-deployment.md](docs/07-deployment.md) | Docker Compose, Nginx, HTTPS overlay, provisioning, and backup/restore |

---

## Limitations and Roadmap

Vaultora is a single-server engineering project, not a certified or managed production cloud service. Known limitations:

- **Single-node deployment:** Nginx, Spring Boot, PostgreSQL, and SeaweedFS are single points of failure on one host; no high availability or automatic failover is claimed.
- **In-memory rate limiting:** Login, registration, and pre-sign rate limits live inside one JVM process.
- **External production prerequisites:** Real DNS domains, TLS certificates (`compose.https.yaml`), `SESSION_COOKIE_SECURE=true`, secret rotation, and strict upstream proxy CIDRs must be configured before public exposure.
- **Backups & observability:** Docker volumes are not backups. Off-host encrypted backups (restore-tested), centralized log shipping, disk-space alerts, and monitoring for `FAILED` background jobs are still required operationally.
- **Deferred features:** Password-recovery email delivery, MFA, CI/CD pipelines, distributed rate limiting, and production-scale load/soak benchmarking under realistic WAN latency remain future work.
- **S3 compatibility scope:** Verified specifically against SeaweedFS `4.58` and AWS SDK for Java v2 `2.61.4`; compatibility with other S3 providers should be integration-tested before switching.

---

## License

Released under the [MIT License](LICENSE).
