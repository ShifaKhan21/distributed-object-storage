# High-Level Design (HLD) — Distributed Object Storage

> **Document Status:** HLD Parts 01–02 — Proposed Architecture & Core Runtime Flows (**Not Yet Implemented**)
> **Inputs:** [docs/01-requirements.md](01-requirements.md) (Approved Requirements) · [docs/02-capacity-estimation.md](02-capacity-estimation.md) (Planning Estimates)
> **Scope:** Part 01 covers overall architecture, boundaries, modules, data ownership, durable workflows, and finalized `RD-01`–`RD-05`. Part 02 covers core simple upload, download, streaming, listing, failure recovery (`F-01`–`F-14`), idempotency, and consistency guarantees. Multipart upload internals, database schemas, REST API contracts, and LLD/class diagrams remain excluded.

**Contents:** Part 01 (Sections 1–11) · **Part 02:** [12. Simple Upload](#12-simple-file-upload-proxied--phase-12) · [13. Streaming](#13-streaming-architecture) · [14. Auth Download](#14-authenticated-file-download-proxied--phase-12) · [15. Direct Download](#15-direct-pre-signed-download-phase-3) · [16. Listing & Metadata](#16-file-listing-and-metadata-retrieval) · [17. Failure Scenarios](#17-failure-scenarios-f-01f-14) · [18. Recovery Sequence](#18-critical-failure-recovery-sequence) · [19. Idempotency](#19-idempotency-strategy-conceptual) · [20. Consistency Guarantees](#20-data-consistency-guarantees)

---

## 1. Architecture Overview

**Distributed Object Storage** is a full-stack, S3-inspired object storage application built as a **modular monolith** in a single monorepo.

- **System purpose:** Provide private, authenticated, quota-enforced file storage with streaming transfers, versioning, resumable multipart uploads, revocable sharing, checksum verification, and durable failure recovery.
- **Architectural style:** Single deployable Spring Boot backend organized into `7` decoupled business and infrastructure modules, paired with a React SPA frontend behind an Nginx same-origin reverse proxy, PostgreSQL for transactional state and durable job records, and an S3-compatible object storage engine (primary candidate: **SeaweedFS**, *pending compatibility testing*).
- **System boundary:** Our application owns authentication, authorization, metadata, quotas, sharing rules, lifecycle states, **local pre-signed URL generation**, and durable workflow coordination. The object storage engine owns physical byte persistence, physical parts, and validation/execution of signed S3 requests.
- **Metadata vs. physical content:** PostgreSQL holds structured, transactional state. Object storage holds binary payloads addressed strictly by internal generated identifiers — never by user-provided filenames.
- **Primary architectural goals:** Correctness under concurrency, low memory usage via streaming, explicit eventual consistency between database and storage, strict per-user isolation, vendor portability through a `StorageProvider` abstraction, and operational simplicity for local and budget single-node deployment.

---

## 2. Architectural Drivers

| Driver | Source (Requirements / Capacity) | Architectural Impact |
| --- | --- | --- |
| **Large file transfers** | `FR-03`, `FR-12`; `10` × `1 GiB` uploads ≈ `10 GiB` buffered vs. `~40 MiB` streamed | Streaming I/O is mandatory; never buffer full files in JVM heap or hold DB transactions open during storage transfers |
| **Storage growth & finite disk** | `FR-25`; Scen. A `66.09 GiB` (`1×`/yr), Scen. B `32.27 TiB` (`1×`/yr) | Separate metadata from object bytes; configurable per-user quotas protect finite VPS SSDs |
| **Bandwidth consumption** | Scen. B: `20.45 TB/mo` combined (`4.72` in / `15.73` out); proxying hits `631 Mbps` aggregate peak | Separate control plane from data plane; direct multipart + pre-signed downloads cut app-server traffic by `81.6%` |
| **File integrity** | `FR-16`, `FR-24`; multipart ETags ≠ SHA-256 | Inline SHA-256 during proxied streaming; `Pending Verification` background streaming check for future direct uploads |
| **Data consistency & durability** | `NFR-04`, `NFR-06`, `FR-10`, `FR-28` | No 2PC across DB and S3; use PostgreSQL-backed durable jobs (at-least-once, idempotent handlers) and strict absence semantics |
| **Concurrent operations** | `FR-18`, `FR-25`, `FR-27`; Little's Law peak `~104` slow uploads (`W=60s`) | Atomic quota reservations, conflict rejection on concurrent version edits, DB connections released before streaming |
| **Limited budget** | `NFR-12`; Scen. A `0.033` peak HTTP RPS, `~27 MiB` DB | Avoid microservices, message brokers, Redis, Kubernetes, or Elasticsearch; run modular monolith + Docker Compose |
| **Storage portability** | `NFR-08`; SeaweedFS pending test | Isolate AWS SDK for Java v2 (`S3Client` + `S3Presigner`) inside `Storage Integration` so SeaweedFS/RustFS/AWS S3 stay swappable |
| **Security & access control** | `FR-01`, `FR-02`, `FR-19`–`FR-21`, `NFR-05` | Same-origin Nginx reverse proxy for server-side session cookies + CSRF; private internal DB/admin ports; distinct app share links vs. short-lived pre-signed URLs |

---

## 3. Architecture Style Selection

| Criterion | Traditional Layered Monolith | **Modular Monolith *(Selected)*** | Microservices |
| --- | --- | --- | --- |
| **Complexity** | Low initially, degrades quickly | **Low–Moderate** (clear module boundaries) | High (network, discovery, distributed tracing) |
| **Development cost** | Low initially | **Low** (single build, shared runtime) | High (multi-pipeline/contract overhead) |
| **Deployment** | Simple (1 artifact) | **Simple** (1 backend artifact via Docker Compose) | Complex (orchestration, independent rollouts) |
| **Maintainability** | Weak (tight cross-layer coupling) | **Strong** (cohesive modules, strict DAG) | Strong *only* with dedicated teams |
| **Transaction management** | Simple local ACID | **Simple local ACID** inside PostgreSQL | Hard (sagas / eventual consistency everywhere) |
| **Scalability** | Single-unit scaling | **Stateless horizontal scaling possible** once media path is externalized | Fine-grained scaling (unneeded at `0.033–16.7` peak HTTP RPS) |
| **Testing** | Fast unit, tangled integration | **Fast unit + clean module/container integration** | Heavy contract + multi-service integration |
| **Operational overhead** | Minimal | **Minimal** (fits 1 developer & small VPS) | High (unjustified for portfolio budget) |

**Justification:** At Scenario A (`0.033` peak HTTP RPS, `~27 MiB` DB) and even Scenario B (`16.7` peak HTTP RPS, `~13.1 GiB` DB), request concurrency does not justify microservices. A modular monolith keeps PostgreSQL transactions simple (including atomic state + durable job persistence), runs on a `16 GiB` laptop and small VPS, and stays extractable later.

**Triggers for Future Service Extraction:** Verification/cleanup workers saturating CPU/NIC on API nodes even after direct transfers are enabled, independent team ownership, or measured need to scale background verification independently from web API nodes.

---

## 4. System Context Diagram

```mermaid
flowchart LR
    user["End User (Browser)"]
    recipient["Sharing Link Recipient (Browser)"]

    subgraph boundary["System Boundary — Distributed Object Storage"]
        platform["Distributed Object Storage Application (Web UI, Backend API, Local URL Signer, Metadata Store)"]
    end

    storage["S3-Compatible Object Storage (SeaweedFS Candidate — Validates Signed Requests)"]
    email["Email Delivery Provider (Pending Selection — Account Recovery Tokens)"]

    user -->|"HTTPS: Manage, upload & download files"| platform
    recipient -->|"HTTPS: Download via revocable share link"| platform
    platform -->|"S3 API (HTTP/HTTPS): Store, read, delete & verify bytes"| storage
    user -.->|"Future Phase 3+: Direct transfer via app-signed URL"| storage
    platform -.->|"Future: Send 15-min single-use recovery token"| email
```

- **Inside boundary:** UI, auth/sessions, authorization, metadata persistence, quota accounting, **local cryptographic signing of pre-signed URLs** (no storage call required), lifecycle orchestration, and durable background workers.
- **Outside boundary:** The S3-compatible object storage engine (validates signed requests and persists bytes/parts) and the future external email delivery provider (selection pending; **not** implemented yet).

---

## 5. Container-Level Architecture (C4-Inspired)

> **Terminology note:** A C4 **container** is an independently runnable architectural unit — **not** necessarily a Docker container.

```mermaid
flowchart TB
    browser["React 19 SPA (Runs in User Browser)"]
    nginx["Nginx Reverse Proxy (Production Same-Origin Edge + TLS)"]
    app["Spring Boot 4.x Modular Monolith (API + Local S3Presigner + Durable Job Runner)"]
    pg[("PostgreSQL 17 (Private Network — Metadata, Sessions, Durable Jobs)")]
    s3[("S3-Compatible Object Storage (Internal API; Controlled HTTPS Endpoint Later)")]

    browser -->|"HTTPS: Static SPA & /api/* (same origin)"| nginx
    nginx -->|"HTTP: Proxied API & control requests"| app
    nginx -->|"HTTP: Proxied file transfers (Phase 1-2)"| app
    app -->|"JDBC/TCP: Metadata, sessions & durable jobs"| pg
    app -->|"S3 API (HTTP): Stream bytes, delete & verify"| s3
    browser -.->|"HTTPS: Direct pre-signed GET/PUT (Phase 3+)"| s3
```

### Deployment Boundaries (`RD-01` Finalized)

| Environment / Container | Deployment Model | Public Exposure | Protocol & Notes |
| --- | --- | --- | --- |
| **React 19 SPA** | Prod: static build served by Nginx. Local dev: Vite dev server with HMR proxying API calls to Spring Boot | Indirect via Nginx (prod) | HTTPS same-origin (prod); localhost HTTP (dev) |
| **Nginx Reverse Proxy** | Independent edge process in production *(optional locally)* | **Public** (`80/443`, TLS) | Serves static SPA and routes `/api/*` to Spring Boot; enforces size/timeout limits |
| **Spring Boot Application** | Independent JVM process | **Internal only** (behind Nginx) | Runs API, local `S3Presigner`, proxied streaming (Phase 1–2), and durable job runner |
| **PostgreSQL 17** | Independent DB process (persistent volume) | **Never public** | Private Docker/VPS network only; JDBC over TCP |
| **Object Storage (SeaweedFS candidate)** | Independent storage process (persistent volume) | Admin/master/filer UIs **never public**. S3 endpoint internal in Phase 1–2; controlled HTTPS endpoint exposed **only** when Phase 3+ direct transfers ship | Must match scheme & `Host` signed by `S3Presigner`, plus strict CORS rules for browser uploads |

**Path Distinction:**
- **API / control path:** Browser → Nginx → Spring Boot → PostgreSQL (same-origin session cookie + CSRF).
- **Proxied transfer path (Phase 1–2):** Browser → Nginx → Spring Boot → Object Storage (and reverse on download); inline SHA-256 computed while streaming.
- **Future direct transfer path (Phase 3+):** Browser receives a URL signed **locally** by Spring Boot (`S3Presigner`, zero call to storage), then transfers bytes directly to/from a browser-accessible HTTPS object-storage endpoint compatible with the signed request.

---

## 6. Backend Module Architecture

### Grouping & Background Inversion

- **Grouped:** `File Management` + `Version Management` → **`File & Version Management`** (a logical file governs its active version pointer, `5`-version cap, restore-as-new-version flow, active-only duplicate check, and `7`-day recycle bin; avoids File↔Version cycles).
- **Clean background boundary (no God module):** **`Background Job Infrastructure`** owns **only** scheduling, durable job persistence/claiming, retry backoff, failure tracking, and restart recovery — **zero** domain business logic and **zero** compile-time dependencies on business modules. Each business module owns its own idempotent job handlers and registers them with the runner while persisting durable job records inside the same local PostgreSQL transaction as its state change.

### Module Responsibilities

| Module | Primary Responsibility | Owned Business Concepts | Direct Dependencies | Outside Its Boundary | Key Failure Considerations |
| --- | --- | --- | --- | --- | --- |
| **`Identity & Access`** | Registration, login/logout, server-side sessions, account disable & `7d` email-verified recovery (`15-min` single-use token) | User account, session state, account status, recovery token | `Background Job Infrastructure` | File metadata, link/upload business rules, storage calls, email provider impl | Brute-force attempts, disabled-account races, expired/reused recovery tokens |
| **`Storage Integration`** | `StorageProvider` port, AWS SDK v2 `S3Client` + local `S3Presigner` adapter; error-outcome classification (`RD-05`) | Internal object keys, streaming I/O, multipart ops, local URL signing, failure classification | *None* | Ownership, quotas, DB metadata, URL-renewal authorization | Timeouts, unknown outcomes, transient errors, SeaweedFS quirks |
| **`Background Job Infrastructure`** | Scheduling, durable PostgreSQL job storage, atomic claiming/leases, retry coordination, failure tracking, restart recovery | Job record, lease/attempt state, backoff schedule | *None* | Domain rules (SHA-256 verification policy, deletion rules, quota release) | Crash mid-job, duplicate/at-least-once delivery, stuck leases |
| **`Quota Management`** | Configurable quota policy, atomic reservations, single-release accounting | User quota, committed bytes, pending-cleanup bytes, active reservation | `Identity & Access` | File content, physical object deletion, streaming | Concurrent oversubscription, double-release on retried cleanup |
| **`File & Version Management`** | Logical files, metadata, search/sort/pagination, duplicates, versioning (`5` visible), restore-as-new-version, recycle bin, permanent delete + domain cleanup/pruning handlers | Logical file UUID, active/superseded/recycle-bin/pending-cleanup versions, suffix resolution | `Identity & Access`, `Quota Management`, `Storage Integration`, `Background Job Infrastructure` | Chunked upload tracking, sharing links, job runner mechanics | Concurrent version edits, swap failure (`5→6→5`), delete during download |
| **`Upload Management`** | Upload initiation, streaming simple & multipart transfers, resume/cancel/retry, idempotent finalization, pre-signed URL signing/renewal + verification/expiry/orphan handlers | Upload session, recorded part numbers & ETags, `Pending Verification`, expiry state | `Identity & Access`, `Quota Management`, `File & Version Management`, `Storage Integration`, `Background Job Infrastructure` | Long-term file listing, sharing links, job runner mechanics | Disconnects, duplicate finalization, late pre-signed completion after account deletion |
| **`Sharing`** | Revocable application sharing links (`1h`/`24h`/`7d`), link validation, revocation handler, download authorization | Sharing link token, expiry, revocation status | `Identity & Access`, `File & Version Management`, `Storage Integration`, `Background Job Infrastructure` | Upload flows, quota accounting, raw storage credentials | Revoked/expired link access, per-IP/per-link abuse |

> **Why every dependency is necessary:** `Storage Integration` and `Background Job Infrastructure` sit at the base with zero internal deps so any module can perform storage operations or enqueue/handle durable jobs without creating cycles. `Identity & Access` depends only on `Background Job Infrastructure` to record durable account-deletion work atomically when disabling an account; downstream modules (`Sharing`, `Upload Management`, `File & Version Management`) own and execute their respective revocation/cancellation/purge handlers asynchronously — **zero circular dependencies**.

### Module Dependency Diagram (Strict Acyclic DAG)

```mermaid
flowchart TD
    upload["Upload Management (+ Verify / Expiry / Orphan Handlers)"]
    sharing["Sharing (+ Link Revocation Handler)"]
    files["File and Version Management (+ Cleanup / Pruning Handlers)"]
    quota["Quota Management"]
    identity["Identity and Access (+ Account Deletion Enqueue)"]
    jobs["Background Job Infrastructure (Scheduling, Claiming, Retries)"]
    storage["Storage Integration (S3Client + Local S3Presigner)"]

    upload --> files
    upload --> quota
    upload --> identity
    upload --> storage
    upload --> jobs

    sharing --> files
    sharing --> identity
    sharing --> storage
    sharing --> jobs

    files --> quota
    files --> identity
    files --> storage
    files --> jobs

    quota --> identity
    identity --> jobs
```

---

## 7. Data Ownership, Multipart State & Reconciliation

| Concept | Authoritative Store | Notes |
| --- | --- | --- |
| User identity, sessions, account status & recovery tokens | **PostgreSQL** | Transactional uniqueness, instant invalidation |
| Logical file metadata (UUID, name, type, owner, timestamps) | **PostgreSQL** | Queryable, indexed, ACID ownership rules |
| File versions & visibility states | **PostgreSQL** | Enforces `5`-version cap & conflict checks |
| **Application upload sessions & expected file metadata** | **PostgreSQL** | Expected size, checksum, duplicate choice, expiry |
| **Recorded part numbers and ETags** | **PostgreSQL** | Tracks confirmed multipart progress for resumption |
| **Application lifecycle & visibility states** | **PostgreSQL** | `Pending Verification`, `Active`, `Pending Physical Cleanup`, recycle bin |
| Storage usage & quota reservations | **PostgreSQL** | Atomic check-and-reserve; single-release accounting |
| Sharing permissions & link revocation | **PostgreSQL** | Immediate revocation independent of storage URL TTLs |
| Durable job queue & cleanup/verification tracking | **PostgreSQL** | Survives restarts; tracks attempts & retry schedule |
| **Physical uploaded parts** | **Object Storage** | Raw chunk bytes before multipart completion |
| **Actual object bytes** | **Object Storage** | Immutable payloads addressed by internal keys |
| **Physical object existence** | **Object Storage** | Ground truth for deletion/absence (`RD-05`) |

- **Temporary divergence & reconciliation:** Recorded PostgreSQL state (e.g., confirmed parts, `Pending Physical Cleanup`, `Pending Verification`) can temporarily differ from physical object storage during crashes, retries, or late direct-upload requests. Periodic reconciliation detects unreferenced/expired parts and retries incomplete cleanups safely.
- **Strict absence rule:** Never treat a storage timeout, connection error, or permission error as confirmed object absence.
- **No cross-store transaction:** PostgreSQL transactions never cover S3 operations — and DB transactions must **never** be held open during external object storage transfers.

---

## 8. Durable Workflows & Delivery Semantics

All crash-sensitive workflows use **PostgreSQL-backed durable work records** rather than in-memory-only events (no message broker introduced):

- Account deletion cleanup (downstream link revocation, upload cancellation, `7d` purge)
- Expired multipart upload cleanup (`24h` inactivity)
- Background object SHA-256 verification (`Pending Verification`)
- Failed physical deletion retries (`Pending Physical Cleanup`)
- Orphaned object reconciliation
- Displaced version pruning cleanup (beyond `5` visible versions)

**Core Guarantees:**
- **Atomic enqueue:** Where applicable, persist the business state transition and its durable work record inside the **same local PostgreSQL transaction**.
- **At-least-once execution:** Workers may retry or re-claim a job after crashes or lease expiry. The system explicitly does **not** claim exactly-once execution.
- **Idempotent handlers:** Every handler must tolerate duplicate runs safely (e.g., releasing quota **at most once**, tolerating already-deleted objects, ignoring already-revoked links).
- **Short DB transactions:** Claim job → commit/release DB connection → execute external S3 call → open short DB transaction to record outcome.

---

## 9. Control Plane and Data Plane

- **Control plane:** Authentication, ownership checks, metadata CRUD, atomic quota decisions, upload coordination, sharing permissions, and **local pre-signed URL generation (`S3Presigner`)**. Small payloads, low RPS, PostgreSQL-backed.
- **Data plane:** Actual file bytes — simple uploads, downloads, multipart chunk transfers, and background SHA-256 verification reads. High bandwidth, streaming-only, validated and executed by object storage.

```mermaid
flowchart LR
    subgraph p1["Phase 1-2: Proxied Data Plane"]
        c1["Browser"] -->|"Control + File Bytes"| app1["Spring Boot"]
        app1 -->|"Metadata + Jobs"| db1[("PostgreSQL")]
        app1 -->|"Streamed Bytes"| s31[("Object Storage")]
    end

    subgraph p2["Phase 3+: Separated Control and Data Planes"]
        c2["Browser"] -->|"Control Plane + Request Signed URL"| app2["Spring Boot (Local S3Presigner)"]
        app2 -->|"Metadata + Durable Jobs"| db2[("PostgreSQL")]
        c2 -.->|"Data Plane: Signed HTTPS PUT/GET"| s32[("Object Storage (Validates Signature)")]
        app2 -.->|"Async SHA-256 Verify Read-Back"| s32
    end
```

**Evolution:** Proxying keeps Phase 1–2 simpler (inline SHA-256, single edge origin). Separating planes in Phase 3+ eliminates double-hop traffic (`-81.6%` aggregate peak app-server traffic with direct multipart + pre-signed downloads in Scenario B), requiring a browser-accessible HTTPS storage endpoint matching the signed URL's `Host` and scheme.

---

## 10. Key Architectural Decisions & Finalized `RD-01`–`RD-05`

| Decision | Problem | Selected Approach | Alternatives | Reasoning & Trade-offs | Reconsideration Trigger |
| --- | --- | --- | --- | --- | --- |
| **Modular monolith** | Clean boundaries without distributed overhead | `7`-module Spring Boot app | Layered monolith; microservices | Fits `0.033–16.7` peak HTTP RPS; local ACID; shared deploy domain | Worker CPU/NIC contention or multi-team scale |
| **PostgreSQL 17** | Transactional metadata & durable jobs | PostgreSQL 17 + Flyway | NoSQL; external queue | ACID quotas, versioning & job enqueue; vertical write limit eventually | Extreme job/metadata write QPS |
| **External object storage** | Store bytes outside DB | S3-compatible (SeaweedFS candidate, *unverified*) | DB BLOBs; local FS | Keeps DB tiny; multipart & pre-signed support; requires compatibility testing | Fails compatibility suite (evaluate RustFS / AWS S3) |
| **Storage abstraction** | Avoid lock-in & isolate SDK | `StorageProvider` + AWS SDK v2 (`S3Client` + `S3Presigner`) | Raw SDK in services | Dependency Inversion, clean mocking, one swap point | Low cost, permanent |
| **Streaming I/O** | Prevent OOM on large files | Stream bytes; release DB connections before I/O | `byte[]` buffering | `10` × `1 GiB` ≈ `40 MiB` vs. `10 GiB` heap | Always required |
| **Same-origin deployment (`RD-01`)** | Secure session cookies & CSRF | **Nginx reverse proxy** serving static SPA + `/api/*` | Separate Vercel origin + cross-site VPS API | Simplifies `HttpOnly`/`SameSite`/`Secure` cookies & CSRF; Vite dev server used locally only; internal DB/admin ports stay private | Global edge CDN needed for static assets |
| **Server-side sessions** | Instant logout/deletion invalidation | Spring Security sessions in PostgreSQL | Stateless JWTs | Immediate revocation; minor per-request DB lookup | Very high RPS or multi-region stateless auth |
| **Account recovery (`RD-02`)** | Verified recovery within `7-day` window | **Verified email token** (single-use, **`15-min` TTL** distinct from `7-day` eligibility window) | Password-only; no recovery | Safe recovery without auto-restoring revoked links; email provider selection still pending (not implemented) | When choosing SMTP/email vendor |
| **Operational defaults (`RD-03`, `RD-04`)** | Prevent abuse & bound worker load | Multipart: `3` uploads/user, `4` parts/upload, `240` part-auth/min/user. Anon share: `30` DL-auth/min/IP (+ per-link limits). Verify worker: max `2` concurrent, `10-min` timeout/attempt, `3` backoff retries (never retry checksum mismatch) | Unbounded concurrency / flat global limits | Initial configurable planning defaults — validate & tune via simulated large-upload, throttling, and slow-storage tests | Measured 429 false positives or verification queue lag |
| **Storage failure semantics (`RD-05`)** | Prevent premature quota release on storage errors | `7`-outcome taxonomy (see below); release quota **only** on confirmed deletion or confirmed absence | Treat any error/404-like failure as deleted | Protects quota accuracy against timeouts/outages; requires provider-specific integration testing | Swapping storage provider |
| **Durable DB-backed jobs** | Survive crashes without a broker | PostgreSQL job table (at-least-once, idempotent) | In-memory events; Redis/Kafka | Zero extra infra; transactional enqueue; polling overhead at huge scale | High job throughput / sub-second dispatch |

### Storage Failure Semantics (`RD-05` — Architectural Contract)

| Outcome Class | Retryable? | Permits Quota Release? | System Action |
| --- | --- | --- | --- |
| **1. Successful operation** | No | **Yes** *(for delete ops)* | Record completion / transition lifecycle state |
| **2. Confirmed object absence** | No | **Yes** *(idempotently, once)* | Confirmed absent by provider-verified check; close cleanup & release quota once |
| **3. Access denied** | No | **No** | Alert/log config or credential error; halt blind retries |
| **4. Transient failure** | **Yes** (capped backoff) | **No** | Keep job pending; retry safely |
| **5. Timeout or unknown outcome** | **Yes** (capped backoff) | **No** | Treat as indeterminate; reconcile before releasing quota |
| **6. Integrity mismatch (SHA-256)** | **No** *(never retry as transient!)* | **No** *(until cleanup confirms removal/absence)* | Mark verification failed; block access; enqueue physical cleanup |
| **7. Permanent configuration error** | No | **No** | Surface operational error; pause affected cleanup until fixed |

> **Compatibility gate:** SeaweedFS + AWS SDK v2 behaviour for `confirmed object absence` vs. transient/permission errors **must** be verified via real container integration tests before relying on absence semantics.

---

## 11. Validation Summary & Remaining Risks

- **Alignment:** All `29` FRs, `12` NFRs, and capacity findings remain satisfied with zero circular dependencies (`Identity & Access`, `Storage Integration`, and `Background Job Infrastructure` sit cleanly without upward dependencies) and zero unapproved infrastructure.
- **Mermaid status:** All `4` diagrams were reviewed **statically** (balanced fences, quoted labels, no HTML tags); rendered visual output is **unverified** until opened in a Mermaid-capable renderer (e.g., GitHub).
- **Single points of failure (local dev / single-node VPS):** Nginx, Spring Boot JVM, PostgreSQL, and single-node SeaweedFS are each SPoFs — no HA is claimed; backups of both PostgreSQL and object volumes are required.
- **Remaining architectural risks & open items:**
  1. **SeaweedFS + AWS SDK v2 compatibility** (multipart, pre-signed URLs, versioning, absence semantics, checksum defaults) remains **unverified**.
  2. **Email delivery provider (`RD-02`)** is not yet selected (needed before implementing `15-min` recovery tokens).
  3. **Direct browser HTTPS storage endpoint (Phase 3+)** must match the signed `Host`/scheme and enforce strict CORS without exposing admin UIs.
  4. **Initial rate-limit & verification defaults (`RD-03`, `RD-04`)** are unmeasured assumptions — tune against real load tests once built.
  5. **Budget VPS disk mismatch:** Lower configurable quotas or attach external storage if a `40–80 GB` SSD cannot fit retained + overhead + DB + OS headroom.

---

# Part 02 — Core File Upload, Download and Failure Recovery Flows

## 12. Simple File Upload (Proxied — Phase 1–2)

Covers `FR-01`–`FR-03`, `FR-07`, `FR-18`, `FR-24`, `FR-25`, `FR-27`. Max size: **`100 MiB`** (`simple` path).

### Three-Phase Execution & Transaction Boundaries

1. **Before transferring bytes — Short Local DB Transaction #1:**
   - Authenticate session, confirm account is active (not disabled), verify CSRF and rate limit.
   - Require an **explicit expected file size** (reject missing/unknown length initially), validate declared metadata (filename sanitization, declared size `≤ 100 MiB`, extension vs. allow-list), handle duplicate active filename choice (`keep both` / `new version` / `cancel`), and enforce concurrent-upload cap (`3`).
   - Generate a **unique internal object identity** (never derived from user filename), persist an **upload-intent record** (`Pending / Reserved`) with an **idempotency key**, grant a **time-limited upload lease + initial fencing token**, and place an **atomic quota reservation** matching the explicit expected size.
   - **Commit and release the DB connection** *before* reading/forwarding file bytes.
2. **During transfer — NO Database Transaction / NO DB Connection Held:**
   - Stream request bytes through Nginx → Spring Boot → `Storage Integration` → Object Storage with **bounded memory**.
   - Periodically renew the upload **heartbeat/lease** (short independent DB update) while bytes flow so slow legitimate uploads are not mistaken for abandoned ones.
   - Wrap the stream to (a) count actual bytes and **abort immediately if actual bytes exceed `100 MiB` or the reserved expected size** (and reject after transfer if actual bytes are smaller than expected), (b) validate actual content signature (magic bytes/container inspection, not just extension or MIME header), and (c) compute **SHA-256 inline**.
   - Await object storage confirmation and classify strictly via `RD-05`. **Do not finalize unconditionally if storage fails or times out.**
3. **After confirmed storage success — Short Local DB Transaction #2:**
   - Confirm exact byte count matches expected size, verify integrity per the strategy below, and run a **conditional state transition** requiring `status = Pending`, matching **fencing token**, non-cancelled intent, and active account.
   - On match: transition intent to `Completed`, activate the logical file/version record, convert reservation to committed usage atomically, and (if displacing beyond `5` visible versions) move the oldest eligible version to `Pending Physical Cleanup` with a durable cleanup job.
   - On stale fencing token / cancelled / disabled account: reject finalization cleanly and schedule safe cleanup of the unused object (never silently expose it).

> **Why storage I/O stays outside DB transactions:** PostgreSQL connection pools are tiny (typically `10–20`). Holding a connection open during a `10–60 s` upload stalls lightweight metadata queries and risks pool exhaustion under modest concurrency (`~17–104` uploads in Scenario B).

```mermaid
sequenceDiagram
    actor User as Browser
    participant Nginx as Nginx Proxy
    participant App as Spring Boot
    participant DB as PostgreSQL
    participant S3 as Object Storage

    User->>Nginx: Upload request (session, CSRF, expected size, metadata, bytes)
    Nginx->>App: Forward request (proxy buffering disabled)
    Note over App,DB: Short DB Tx #1 (released before byte transfer)
    App->>DB: Validate session, account, explicit size (<=100 MiB), allow-list, cap (3)
    App->>DB: Persist Pending intent (unique key, lease, fencing token) + atomic quota reservation
    DB-->>App: Committed (DB connection released)

    Note over App,S3: NO DB transaction held during streaming (periodic heartbeat renews lease)
    App->>S3: Stream bytes (enforce exact size limit, sniff type, compute SHA-256 inline)
    alt Storage confirms upload (RD-05: Success)
        S3-->>App: Upload confirmed
        Note over App,DB: Short conditional DB Tx #2 (check status + fencing token + account + size/checksum)
        App->>DB: Finalize file/version Active + convert reservation once (prune >5 if needed)
        DB-->>App: Committed
        App-->>Nginx: File metadata response
        Nginx-->>User: Upload complete
    else Storage error or uncertain outcome (RD-05)
        S3-->>App: Definite failure OR timeout/unknown
        Note over App,DB: Do NOT finalize unconditionally
        App->>DB: Short Tx: mark Failed (definite, no bytes) OR leave Pending for reconciliation (uncertain)
        App-->>Nginx: Clear error / uncertain-status response
        Nginx-->>User: Retryable / status message
    end
```

### Upload Ownership, Leases & Fencing Tokens

Slow legitimate uploads must **not** be treated as abandoned crashes:

- **Ownership & lease:** When an upload starts, the worker holds a time-limited **upload lease** tied to a **monotonic fencing token** (generation counter) persisted on the upload intent.
- **Heartbeat renewal:** While bytes actively flow, the worker periodically extends the lease expiry in a tiny separate DB call.
- **Stale worker detection:** Only after the lease expires (no heartbeat beyond threshold) is an intent eligible for recovery claiming — **never** while a lease is valid.
- **Fencing against races:** When background recovery claims a stale intent, it **atomically increments the fencing token**. Every subsequent state transition (`finalize`, `fail`, `mark cleanup`) requires matching `status` **and** `fencing_token`. If the original slow worker wakes up late, its conditional update affects zero rows and **cannot** overwrite recovery or make a cancelled/abandoned object visible.
- **Lease expiry ≠ storage stopped:** An expired lease only revokes *application ownership*; an in-flight S3 request may still finish later (see Section 18 on late writes).

### File Size & Quota Enforcement Rules

Initial simple uploads **require an explicit expected file size** before reserving quota:

| Case | Enforcement & Outcome |
| --- | --- |
| **Missing / unknown content length** | **Rejected upfront** before reserving quota or opening storage write |
| **Declared size > `100 MiB` max** | **Rejected upfront** (simple upload path) |
| **Declared size > available quota** | **Rejected upfront** by atomic reservation check |
| **Actual streamed bytes > declared size (or > `100 MiB`)** | **Aborted mid-stream**, rejected, intent moved to cleanup/failure; quota never bypassed |
| **Actual streamed bytes < declared size** | **Rejected on mismatch** after transfer; unused object queued for cleanup and reservation released only after confirmed deletion/absence |

### Checksum Verification Strategy

Computing a hash is **not** the same as verifying stored bytes:

| Checksum Concept | What It Actually Proves | Limitation |
| --- | --- | --- |
| **Client-provided expected SHA-256** | Client's claimed digest (detects accidental transit corruption) | Untrusted alone — cannot prove file safety |
| **Server-computed SHA-256 (incoming stream)** | Exact digest of bytes *received by Spring Boot* | Alone, does not independently confirm what landed on storage if storage silently corrupted or truncated bytes |
| **Storage-provider checksum validation** | End-to-end check enforced by storage itself upon PUT | **SeaweedFS support is unverified** — requires integration testing before relying on it |
| **Independent read-back verification** | Stored object bytes read back from storage match expected SHA-256 | Costs `1×` internal read bandwidth; used for direct multipart & uncertain crash recovery |

- **When expected SHA-256 is present:** Compare against server-computed/verified SHA-256; mismatch fails verification (never retried as transient).
- **When expected SHA-256 is missing:** For proxied simple uploads, server computes SHA-256 inline and pairs it with verified size + provider checksum validation (*once tested*). Avoid unnecessary full-object read-back on every simple upload **only** if equivalent provider-side integrity validation is verified in tests.
- **Crash before checksum persisted:** During recovery, if no trustworthy persisted/provider-verified digest exists, **never silently mark the file as verified** — perform independent read-back (if expected digest exists) or transition to failed verification / cleanup rather than serving unverified bytes.

---

## 13. Streaming Architecture

**Data Path (Phase 1–2):** `Browser → Nginx → Spring Boot → Storage Integration → Object Storage`.

| Approach | JVM / Disk Overhead | Memory at `10 × 1 GiB` | Backpressure & Risks | Verdict |
| --- | --- | ---: | --- | --- |
| **Entire-file buffering** (`byte[]`) | Whole file in JVM heap | `~10 GiB` (**OOM crash**) | Blocks GC, crashes pod/VPS | **Rejected** |
| **Temporary disk spooling** | Whole file copied to `/tmp` first | Low heap, **high disk I/O & space** | Doubles write I/O; fills small VPS SSD; leaks temp files on crash | **Avoid for large payloads** |
| **Bounded-memory streaming** | Small fixed buffer per active stream (`~4 MiB` est. incl. TLS/SDK) | **`~40 MiB`** *(from capacity doc)* | Propagates slow-consumer pressure; ties up servlet thread | **Selected** |

**Key Runtime Concerns:**
- **Backpressure & slow clients:** Bounded buffers let TCP flow control slow the sender when object storage lags (and vice versa), preventing runaway heap growth — but slow clients keep request threads occupied longer (Little's Law: `~104` active uploads at `W = 60 s` in Scenario B!).
- **Thread occupancy & timeouts:** Separate read/connect timeouts for client vs. object storage; keep `proxy_read_timeout` / `proxy_send_timeout` aligned with large uploads without allowing indefinite hangs.
- **Connection management:** Pool outbound HTTP connections to object storage inside `Storage Integration` with bounded concurrency; always close response/request streams in finally/try-with-resources.

> **Critical Warning — `InputStream` alone does NOT guarantee end-to-end streaming:** Hidden buffering frequently sneaks in at multiple layers. The following **must** be explicitly verified during implementation:
> 1. **Nginx proxy buffering:** Disable `proxy_request_buffering` on upload routes (and `proxy_buffering` on download routes) so Nginx does not spool entire files to disk.
> 2. **Servlet / Spring multipart buffering:** Standard servlet `@RequestPart` / `MultipartFile` often spills uploads to temp disk above a small threshold; verify streaming multipart parsing (or raw streaming body) directly.
> 3. **Storage SDK buffering:** Verify how AWS SDK for Java v2 handles `InputStream` length, retries, and checksum calculation (unknown-length streams or automatic signing/checksum features can trigger hidden buffering or spooling in some configurations).

---

## 14. Authenticated File Download (Proxied — Phase 1–2)

Covers `FR-02`, `FR-04`, `FR-06`, `NFR-05`.

1. **Short DB read (released before streaming):** Authenticate session, verify account active, verify ownership, verify file/version is **Active** or **Superseded (Retained)** (explicitly blocking `Pending`, `Pending Verification`, `Pending Physical Cleanup`, and soft-deleted files), resolve the **specific version's internal object key** and sanitized filename/content type. **Release the DB connection immediately.**
2. **Stream from object storage:** Open object byte stream via `Storage Integration`. If storage reports `Confirmed object absence` (`RD-05`), return a controlled error and log an inconsistency event for reconciliation (do **not** expose internal keys).
3. **Safe response headers:** Send `Content-Disposition: attachment` with sanitized original filename, `X-Content-Type-Options: nosniff`, validated `Content-Type`, and known `Content-Length`.
4. **Client disconnect & cleanup:** Handle aborted client sockets quietly (expected event, not a crash alert), close the upstream storage stream immediately to free pooled HTTP connections, and avoid writing partial error JSON into an already-started binary response.
5. **Concurrent deletion / permission change:** Because authorization is checked before streaming begins, an in-flight download may finish from the storage object snapshot (or abort cleanly if deleted mid-stream); all **subsequent** requests are denied immediately.
6. **Future capability — HTTP Range requests:** Byte-range (`206 Partial Content`) support is deferred; useful later for resumable downloads and MP4 video seeking.

```mermaid
sequenceDiagram
    actor User as Browser
    participant Nginx as Nginx Proxy
    participant App as Spring Boot
    participant DB as PostgreSQL
    participant S3 as Object Storage

    User->>Nginx: Request file download (optional version)
    Nginx->>App: Forward request (proxy buffering disabled)
    Note over App,DB: Short DB read (connection released before streaming)
    App->>DB: Verify session, ownership, visibility (not trash/pending), resolve key & metadata
    DB-->>App: Object key, size, validated type, sanitized filename
    App->>S3: Open object byte stream
    alt Object exists
        S3-->>App: Byte stream
        App-->>Nginx: Headers (attachment, nosniff, length) + streamed bytes
        Nginx-->>User: Streamed file download
    else Confirmed object absence (RD-05)
        S3-->>App: Confirmed absence
        App-->>Nginx: Controlled unavailable error (no internal keys)
        Nginx-->>User: Error response
    end
    Note over App,S3: Always close storage stream on completion or client disconnect
```

---

## 15. Direct Pre-signed Download (Phase 3+)

Covers `FR-21`, `NFR-05`, and capacity findings from [docs/02-capacity-estimation.md](02-capacity-estimation.md).

1. Client requests download authorization for a file/version.
2. Spring Boot checks session, active account, ownership, and visibility in PostgreSQL, selects the **version-specific internal object key**, and generates a **`5-minute` pre-signed GET URL locally** via AWS SDK v2 **`S3Presigner`** (zero network call to object storage; response headers embedded in signature).
3. Browser downloads bytes **directly** from the **controlled HTTPS object-storage endpoint** (matching the signed `Host`/scheme). Object storage validates the SigV4 signature and expiry before streaming bytes.
4. **Renewal & revocation limits:** Renewal requires a fresh authorization check (denied if deleted, unowned, or account disabled). Previously issued URLs **cannot be immediately revoked** and may remain usable until the `5-minute` TTL expires.

```mermaid
sequenceDiagram
    actor User as Browser
    participant App as Spring Boot (Local S3Presigner)
    participant DB as PostgreSQL
    participant S3 as Object Storage (HTTPS Endpoint)

    User->>App: Request download URL (file / version)
    App->>DB: Verify session, ownership & visibility, resolve version object key
    DB-->>App: Authorized object key + headers
    Note over App: Local SigV4 signing (5-min TTL, zero call to S3)
    App-->>User: Short-lived pre-signed GET URL
    User->>S3: HTTPS GET directly to signed URL
    S3->>S3: Validate SigV4 signature & expiry
    S3-->>User: Streamed object bytes (attachment headers)
```

| Dimension | Proxied Download (Phase 1–2) | Direct Pre-signed Download (Phase 3+) |
| --- | --- | --- |
| **Bandwidth (Scen. B, `15.73 TB/mo` egress)** | App server moves `2×` download bytes (`~485 Mbps` peak combined in/out) | **`0` client download bytes through Spring Boot** (`-81.6%` combined with direct multipart!) |
| **App memory & threads** | Occupies servlet thread + `~4 MiB` stream buffer for full duration | Milliseconds only; releases thread immediately |
| **Security & access control** | Fully hides storage endpoint; checked per request | Exposes scoped HTTPS storage endpoint; requires matching `Host` & CORS |
| **Revocation** | Immediate on next request | **Delayed up to `5 min` TTL** for already-issued URLs |
| **Operational complexity** | Lower (single edge origin) | Higher (TLS storage endpoint, `Host` signing alignment, CORS) |
| **Observability** | App logs every completed/aborted byte transfer | App logs URL *issuance*; download completion/errors live in storage/proxy logs |

---

## 16. File Listing and Metadata Retrieval

Covers `FR-05`, `FR-06`, `FR-11`.

- **Why query PostgreSQL (never S3 `ListObjects` per request):** Object storage lacks user ownership, rich search/filtering, version visibility rules, recycle bin flags, `Pending Verification` status, and consistent sorting/pagination. Listing physical storage on every page load is slow, insecure, and leaks internal state.
- **Visibility rules:** Ordinary listings return **only** the caller's files in **`Active`** state — explicitly excluding incomplete uploads (`Pending / Reserved`), `Pending Verification`, `Pending Physical Cleanup`, failed uploads, and soft-deleted recycle bin items.
- **Metadata & version info:** Returns logical UUID, sanitized filename, active version size, validated content type, SHA-256 digest, timestamps, and count of **visible** retained versions (max `5`).
- **Filtering, searching & sorting:** Scoped strictly to authenticated owner; deterministic tie-breaker (e.g., primary sort field + unique file UUID) prevents duplicate or skipped rows across pages.

| Pagination Approach | Strengths | Trade-offs | Recommendation |
| --- | --- | --- | --- |
| **Offset pagination** | Simple UI page numbers (`1, 2, 3...`), easy random page jump | Deep offsets scan skipped rows; minor drift under concurrent inserts | **Recommended initially (Phase 1–2)** with deterministic `(sort_col, file_id)` ordering and capped page size |
| **Cursor (keyset) pagination** | Stable under concurrent changes; constant cost at deep pages | No arbitrary page-number jumping; slightly more client/query complexity | **Adopt later** if per-user catalogs grow large enough to make deep offsets slow |

---

## 17. Failure Scenarios (`F-01`–`F-14`)

> **Golden Rules:** Never assume a timeout means an operation failed. Never blindly delete an object after an uncertain DB commit. Never release a reservation twice.

| ID | Failure Scenario | Failure Point | Expected System State | User-Visible Behaviour | Recovery Mechanism | Quota Implication | Retry Eligible? |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `F-01` | DB fails before quota reservation | Pre-transfer Tx #1 | Nothing persisted; no storage write occurred | Immediate error; upload not started | None needed | Unchanged | Yes (safe) |
| `F-02` | Storage upload fails after reservation | During/end of S3 PUT | Intent stays `Pending`; definite storage failure recorded as `Failed` | Clear upload-failed error | Mark failed (or enqueue cleanup if uncertain per `RD-05`) | Released once on confirmed failure/no bytes | Yes (up to `3` backoff) |
| `F-03` | Client disconnects during upload | Mid-stream | Intent remains incomplete; stream aborted & resources closed | Upload stops/fails in UI | Expire after `24h` inactivity; clean any partial data | Held until fail/cancel/expiry confirms cleanup | Yes (new/resumed attempt) |
| `F-04` | Storage succeeds, DB finalization fails | Post-S3 Tx #2 | Object exists; intent remains `Pending` with recorded key | Error (never falsely reported saved) | Periodic reconciliation discovers stale intent & verifies object (Sec. 18) | Reservation stays **held** until resolved | Yes (same op identity) |
| `F-05` | DB commit outcome is unknown | Tx #2 commit timeout/drop | Commit may or may not have succeeded | "Status uncertain — retrying" / timeout error | Re-query intent status by stable operation identity; **never blindly delete object** | Unchanged until state confirmed | Yes (idempotent check first) |
| `F-06` | Server crashes during file transfer | Mid-stream JVM crash | Intent stays `Pending`; partial stream dropped | Connection reset / upload error | Sweep detects stale intent after timeout; checks storage (`RD-05`); cleans/releases | Held until cleanup/absence confirmed | Yes |
| `F-07` | Server crashes after object created, before metadata finalize | Between S3 PUT & Tx #2 | Object exists; intent stays `Pending` | Connection reset | Reconciliation sees object + `Pending` intent; promotes or cleans safely (Sec. 18) | Held until reconciled | Yes (same op identity) |
| `F-08` | Checksum mismatch (SHA-256) | Inline verify or `Pending Verification` | Never becomes `Active`; marked `Verification Failed` + cleanup queued | Integrity error; file not saved | Delete object asynchronously; **never retry as transient** | Released once **after** confirmed deletion/absence | Only fresh re-upload |
| `F-09` | User retries upload after timeout | Client retry | Duplicate request shares operation identity | Replays prior success or resumes/reports status | Idempotency guard returns existing outcome (Sec. 19) | Charged **at most once** | Yes (with same op ID) |
| `F-10` | DB metadata exists, physical object missing | Download / `HEAD` | DB says `Active`; storage confirms absence (`RD-05`) | Controlled unavailable error | Flag inconsistency for operator/reconciliation (never auto-hide silently) | Unchanged pending review/repair | No (requires repair) |
| `F-11` | Client disconnects during download | Mid-download | Server closes upstream S3 stream quietly; DB unchanged | Download stops on client | Pool returns HTTP connection cleanly | Unchanged | Yes |
| `F-12` | Storage timeout / unknown outcome | Any S3 call | Outcome treated as **indeterminate** (`RD-05`) | Clear temporary error | Reconciliation checks object state before deciding commit vs. cleanup | **Never release quota on timeout** | Yes (reconcile first) |
| `F-13` | User account disabled during upload | Before/during Tx #2 | Account disabled; Tx #2 sees inactive account & refuses finalization | Upload rejected; session terminated | Object/intent queued for cleanup via durable job | Held until cleanup confirms removal/absence | No |
| `F-14` | File deletion races with download init | Download auth check vs. delete Tx | Whichever commits first wins cleanly | Active download may finish or stop; next fails | Subsequent requests/renewals denied (`5-min` pre-signed URL limit applies) | Unchanged by download | No (if deleted) |

---

## 18. Critical Failure Recovery Sequence (Unknown Commit & Late Writes)

Scenario: **Object storage confirms the upload, but PostgreSQL metadata finalization fails or its commit response is lost (`F-04` / `F-05` / `F-07`).**

> **Why recovery works even when PostgreSQL is unavailable:** We do **not** try to insert a new recovery job into a dead database. The **upload intent, unique internal object key, expected size/checksum, lease/fencing token, and quota reservation were already committed in Tx #1 *before* touching object storage.**

### Inspecting Authoritative State First (Before Any Retry or Cleanup)

| Persisted Intent State | Meaning | Required Action |
| --- | --- | --- |
| **Already `Completed`** | Lost response — Tx #2 actually committed | Replay existing success; **do not** re-upload, delete, or charge quota again |
| **Still `Pending` (expired lease)** | Tx #2 rolled back or crashed before commit | Claim recovery with **new fencing token**, inspect storage (`RD-05`), verify integrity, finalize conditionally |
| **`Cancelled` / `Failed`** | Upload superseded or account disabled | Schedule/continue safe cleanup; **never** make object visible |
| **DB temporarily unavailable** | Unknown commit outcome | **Wait and retry** — never perform destructive cleanup blindly |

```mermaid
sequenceDiagram
    participant App as Original Worker (token=N)
    participant DB as PostgreSQL
    participant S3 as Object Storage
    participant Rec as Reconciler

    Note over App,DB: Tx #1 already committed: Pending intent, unique key, expected size, token=N, reservation
    App->>S3: Stream bytes to unique object key
    S3-->>App: Upload confirmed
    App-xDB: Tx #2 response lost / DB error (outcome unknown)
    Note over App: Do NOT blindly delete object or write a new job to an unavailable DB

    Note over Rec,DB: Once DB is reachable, inspect authoritative persisted state FIRST
    Rec->>DB: Read intent status & lease expiry
    alt Already Completed (Tx #2 actually committed)
        DB-->>Rec: Completed (file metadata)
        Note over Rec: No-op / replay success (zero re-upload, zero double charge)
    else DB temporarily unavailable
        Note over Rec: Wait and retry (NO destructive action)
    else Cancelled or Failed
        DB-->>Rec: Closed state
        Rec->>S3: Delete object -> release quota once on confirmed delete/absence
    else Pending with expired lease
        Rec->>DB: Claim recovery atomically (set token=N+1, renew lease)
        DB-->>Rec: Claimed (token=N+1)
        Rec->>S3: Inspect object & verify size/integrity (RD-05)
        alt Object valid AND account active
            Rec->>DB: Conditional Tx (status=Pending AND token=N+1): finalize Active + convert reservation
            Note over App,DB: Late Tx #2 from original worker (token=N) affects 0 rows (fenced out!)
        else Confirmed absence (RD-05)
            Rec->>DB: Conditional Tx (token=N+1): mark Failed/Closed + release reservation once
        else Integrity mismatch or unverified / account disabled
            Rec->>DB: Conditional Tx (token=N+1): mark Failed + enqueue Pending Physical Cleanup
            Rec->>S3: Delete object -> release quota once on confirmed delete/absence
        else Transient error / timeout (RD-05)
            Rec->>DB: Keep Pending, bump retry backoff (NEVER release quota)
        end
    end
```

### Confirmed Absence & Late Writes

- **Point-in-time limit:** A `Confirmed object absence` at instant $T$ does **not** prove a timed-out upload from an expired worker cannot land at $T + \Delta$.
- **How late writes stay harmless:**
  1. Recovery transitions the abandoned/expired intent to a closed state (`Failed` / `Cancelled`) using the incremented **fencing token**, so the expired worker can **never** flip the upload to `Active` or double-adjust quota even if its object appears later.
  2. Subsequent **orphan-detection and repeat-cleanup sweeps** scan for objects whose unique internal keys belong to closed/superseded/unreferenced intents (older than a safety grace period) and delete them safely without affecting any active operation.

---

## 19. Idempotency Strategy (Conceptual)

*(Conceptual only — concrete table schemas and HTTP headers/contracts belong to later design documents.)*

- **Retry vs. intentional duplicate:** Retrying a timed-out request reuses the **same stable operation identity**; intentionally uploading a second copy uses a **new** operation identity (triggering normal duplicate-filename rules).
- **Preventing duplicate finalization & charging:** A stable operation identity binds upload initiation, object key, quota reservation, and finalization so repeats resolve to **one** logical transition and **one** quota charge.
- **Concurrent duplicate requests:** Atomic uniqueness/state checks ensure only the first caller executes the transition; concurrent duplicates wait, replay the committed result, or receive a clean in-progress/conflict status.
- **Same operation identity, different payload/metadata:** Reject explicitly as a conflict — never silently overwrite or mix request payloads under an existing operation ID.
- **Replaying successful outcomes:** If finalization already succeeded, repeating the request returns the already-committed file metadata without touching storage or quota again.
- **Recovering uncertain operations:** Clients/workers inspect the persisted state for that operation identity first instead of blindly restarting or deleting storage objects.

---

## 20. Data Consistency Guarantees

| System Invariant | Enforced By | Guarantee Type |
| --- | --- | --- |
| Only finalized and integrity-verified files are downloadable | Visibility state gates in `File & Version` / `Sharing` | **Strong (local DB)** |
| Failed uploads never appear as completed files | State transition only inside Tx #2 after confirmation + SHA-256 | **Strong (local DB)** |
| Quota enforcement never exceeds limit under concurrency | Atomic reservation check-and-hold per user | **Strong (local DB)** |
| Reservations cannot be converted or released twice | Idempotent state-transition guard (conditional update) | **Strong (local DB)** |
| Retries do not create unintended duplicate versions | Stable operation identity + uniqueness guard | **Strong (local DB)** |
| A completed file version references its intended physical object | Unique immutable internal key written at Tx #1 + verified at Tx #2 | **Strong** *(metadata link)* + **Eventual** *(storage availability)* |
| Cleanup never removes another operation's object | Every upload/version owns a unique internal key; cleanup checks state before delete | **Strong (key isolation)** + **Eventual (execution)** |
| Storage state converges after crashes, failed deletes, or uncertain commits | Pre-persisted `Pending` intent + `RD-05` + idempotent periodic reconciliation | **Eventual consistency** |

**Status note:** All flows, guarantees, and recovery sequences in Part 02 are **proposed designs (not yet implemented)** and must be validated with real PostgreSQL and S3-compatible container failure-injection tests.

