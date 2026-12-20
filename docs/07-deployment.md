# 07 — Deployment Guide (Single-Server Docker Compose & Nginx)

> **Important:** Vaultora is packaged for reproducible, single-server deployment using Docker Compose and unprivileged Nginx. It is **not** claimed production-ready until TLS/HTTPS, real domains, off-host backups, monitoring/alerting, and load testing under production hardware and network latency are independently verified.

---

## 1. Architecture Overview

| Service | Image | Network(s) | Exposed Host Port (Local Verify) | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `nginx` | `nginx/nginx-unprivileged:1.30.9-alpine` | `edge_net` | `127.0.0.1:8088`, `127.0.0.1:8334` | Serves Vite SPA, proxies `/api/*` streaming, exposes locked-down S3 object gateway (`GET`/`PUT`/`HEAD`/`OPTIONS` on `/${S3_BUCKET}/*` only) |
| `backend` | `eclipse-temurin:21.0.13.1_2-jre-alpine-3.24` (build: JDK 21) | `edge_net`, `data_net` | **None** | Spring Boot 4 / Java 21 API, Flyway `V1`–`V11`, Spring Session JDBC, local `S3Presigner`, background workers |
| `postgres` | `postgres:17.12-alpine` | `data_net` (`internal: true`) | **None** | Metadata, sessions, quotas, sharing hashes, background jobs (`deploy_postgres_data`) |
| `seaweedfs` | `chrislusf/seaweedfs:4.58` | `data_net`, `edge_net` | **None** | Private S3-compatible object storage (`deploy_seaweedfs_data`) |
| `storage-init` | `chrislusf/seaweedfs:4.58` | `data_net` | **None** | Idempotent one-shot bucket creator (`HEAD` / `PUT` via `curl --aws-sigv4` with credentials piped via `-K -`) |

- **`data_net` is `internal: true`:** Neither PostgreSQL nor SeaweedFS can reach the public internet or accept direct host connections in `compose.deploy.yaml`.
- **Two S3 endpoints:** Spring Boot talks internally to `http://seaweedfs:8333`. `S3Presigner` signs browser URLs against `S3_PUBLIC_ENDPOINT` (`http://127.0.0.1:8334` locally; `https://s3.example.com` in production). Nginx preserves `Host`, raw URI, and query strings without rewriting so SigV4 signatures validate.
- **No query-string or share-token logging:** Nginx uses a custom `vaultora_safe` log format that logs `$uri` only (never `$request_uri`) and replaces `/api/v1/public/shares/<token>` with `/api/v1/public/shares/REDACTED`.
- **No public Actuator access:** `/actuator/*` returns `403` through Nginx. Container health probes hit `http://127.0.0.1:8080/actuator/health` strictly inside the container.

---

## 2. Prerequisites

- Docker Engine & Docker Compose v2/v5 (Linux containers enabled on Windows via WSL 2).
- For local development outside Docker: Eclipse Temurin **JDK 21**, Maven Wrapper (`backend/mvnw.cmd`), Node.js 24, npm.
- For production HTTPS: two DNS hostnames (e.g., `vaultora.example.com` and `s3.example.com`) and TLS certificates (`fullchain.pem` and `privkey.pem`).

---

## 3. Local Development vs. Docker Deployment

- **Local development** continues using `compose.yaml` (`distributed-object-storage` project, PostgreSQL `127.0.0.1:5432`, SeaweedFS `127.0.0.1:8333`, `.env`) alongside `backend` on `:8080` and Vite on `:5173`.
- **Isolated deployment packaging** uses `compose.deploy.yaml` (`vaultora-deploy` project, separate volumes `deploy_postgres_data` and `deploy_seaweedfs_data`, `.env.deploy`, Nginx app on `127.0.0.1:8088`, S3 gateway on `127.0.0.1:8334`). It never touches development volumes or `.env`.

---

## 4. Generating Credentials & Environment Setup

Copy `.env.deploy.example` to `.env.deploy` (`.env.deploy` is ignored by Git; never commit it):

```powershell
Copy-Item .env.deploy.example .env.deploy
```

Generate strong random credentials in PowerShell (do not paste real values into chat, issues, or Git):

```powershell
function New-RandomHex([int]$Bytes = 24) {
    $buf = New-Object byte[] $Bytes
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($buf)
    ($buf | ForEach-Object { $_.ToString("x2") }) -join ""
}

# Print locally only to copy into .env.deploy:
"POSTGRES_PASSWORD=$(New-RandomHex 24)"
"S3_ACCESS_KEY=$(New-RandomHex 16)"
"S3_SECRET_KEY=$(New-RandomHex 32)"
```

### Required Environment Variables

| Variable | Example (Local Verify) | Production HTTPS Value |
| :--- | :--- | :--- |
| `POSTGRES_DB` | `vaultora` | `vaultora` |
| `POSTGRES_USER` | `vaultora_app` | Dedicated least-privilege DB user |
| `POSTGRES_PASSWORD` | random hex | Strong secret from secret manager |
| `S3_BUCKET` | `vaultora-data` | Dedicated lowercase bucket (no dots) |
| `S3_REGION` | `us-east-1` | Provider region |
| `S3_ACCESS_KEY` / `S3_SECRET_KEY` | random hex | Strong unique S3 credentials |
| `S3_PUBLIC_ENDPOINT` | `http://127.0.0.1:8334` | `https://s3.example.com` |
| `APP_PUBLIC_BASE_URL` | `http://127.0.0.1:8088` | `https://vaultora.example.com` |
| `S3_CORS_ALLOWED_ORIGINS` | `http://127.0.0.1:8088` | `https://vaultora.example.com` (no `*`) |
| `SESSION_COOKIE_SECURE` | `false` *(HTTP localhost only!)* | `true` *(mandatory)* |
| `FORWARD_HEADERS_STRATEGY` | `native` | `native` (trusted internal proxy CIDRs only) |
| `DIRECT_DOWNLOADS_ENABLED` | `true` | `true` |
| `DIRECT_UPLOADS_ENABLED` | `true` | `true` |
| `ADMIN_BOOTSTRAP_EMAIL` | *(blank)* | Existing `ACTIVE` user email (one-time only) |

---

## 5. Starting, Checking, and Stopping Services

Validate Compose configuration (never prints expanded secrets if `--quiet` is used):

```powershell
docker compose -f compose.deploy.yaml --env-file .env.deploy config --quiet
```

Build and start the deployment stack:

```powershell
docker compose -f compose.deploy.yaml --env-file .env.deploy up -d --build
```

Check container status and health:

```powershell
docker compose -f compose.deploy.yaml --env-file .env.deploy ps
Invoke-RestMethod http://127.0.0.1:8088/healthz
```

View sanitized logs (follow with `-f`, always inspect before sharing externally):

```powershell
docker compose -f compose.deploy.yaml --env-file .env.deploy logs --tail 100 nginx backend
```

Stop containers safely **without** removing volumes:

```powershell
docker compose -f compose.deploy.yaml --env-file .env.deploy down
```

> Never run `docker compose down -v` or `docker system prune --volumes` on an environment holding real data.

---

## 6. Administrator Provisioning

Vaultora never auto-creates a default admin account or promotes the first registered user.

1. Register a normal account through the UI (`POST /api/v1/auth/register`).
2. Temporarily set `ADMIN_BOOTSTRAP_EMAIL=<registered-email>` in `.env.deploy`.
3. Recreate only the backend container:
   ```powershell
   docker compose -f compose.deploy.yaml --env-file .env.deploy up -d backend
   ```
4. Confirm admin access, then **clear `ADMIN_BOOTSTRAP_EMAIL=`** from `.env.deploy` and recreate `backend` again so the bootstrap variable does not linger.

---

## 7. Production HTTPS Configuration (`compose.https.yaml`)

1. Point DNS `A`/`AAAA` records for `VAULTORA_APP_DOMAIN` and `VAULTORA_S3_DOMAIN` to your server (using separate hostnames isolates storage requests from application cookies).
2. Provision TLS certificates (e.g., Let's Encrypt / Certbot or ACME client) placing `fullchain.pem` and `privkey.pem` in a read-only host directory readable by Nginx UID `101`.
3. Set in `.env.deploy`:
   - `VAULTORA_APP_DOMAIN=vaultora.example.com`
   - `VAULTORA_S3_DOMAIN=s3.example.com`
   - `TLS_CERT_DIR=/etc/letsencrypt/live/vaultora.example.com` (or your cert dir)
   - `SESSION_COOKIE_SECURE=true`
   - `APP_PUBLIC_BASE_URL=https://vaultora.example.com`
   - `S3_PUBLIC_ENDPOINT=https://s3.example.com`
   - `S3_CORS_ALLOWED_ORIGINS=https://vaultora.example.com`
   - `APP_BIND_ADDR=0.0.0.0`, `HTTP_HOST_PORT=80`, `HTTPS_HOST_PORT=443`
4. Start with both Compose files:
   ```powershell
   docker compose -f compose.deploy.yaml -f compose.https.yaml --env-file .env.deploy up -d --build
   ```
5. If fronted by an upstream load balancer or CDN, uncomment `set_real_ip_from` in `infra/nginx/https.conf.template` scoped strictly to that proxy's IP/CIDR — never `0.0.0.0/0`.

---

## 8. Backup & Recovery

> **Docker volumes alone are NOT backups.** They live on the same host disk and fail together with hardware loss, accidental deletes, or filesystem corruption. Always store encrypted backups **off-host** and periodically practice restoring to an isolated environment.

### PostgreSQL Logical Backup (`pg_dump`)

```powershell
# Export inside container without exposing DB port publicly:
docker compose -f compose.deploy.yaml --env-file .env.deploy exec -T postgres `
    sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --format=custom' > vaultora-pg-backup.dump
```

### PostgreSQL Restore (`pg_restore` into an isolated empty database)

```powershell
Get-Content -AsByteStream vaultora-pg-backup.dump |
    docker compose -f compose.deploy.yaml --env-file .env.deploy exec -T postgres `
        sh -c 'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner'
```

### SeaweedFS Object Data Backup

- **Option A (recommended on single host):** Stop writes briefly (or use filesystem/LVM/cloud-volume snapshots) and archive the `deploy_seaweedfs_data` volume contents off-host with encryption.
- **Option B (live logical sync):** Use an S3-compatible sync tool with a read-only backup credential to mirror `s3://<bucket>` to an off-host object store / backup target.
- **Consistency rule:** Back up PostgreSQL and SeaweedFS closely together. Always restore **PostgreSQL and SeaweedFS together** and confirm active file SHA-256 checks and `storage_quotas` totals before opening traffic.

---

## 9. Troubleshooting

| Symptom | Likely Cause & Fix |
| :--- | :--- |
| `backend` fails with `NoSuchBucket` | Check `storage-init` logs (`docker compose -f compose.deploy.yaml logs storage-init`). Re-run `up -d storage-init` safely (idempotent). |
| Direct upload fails with CORS or `403 SignatureDoesNotMatch` | Ensure `S3_PUBLIC_ENDPOINT` matches the exact browser origin+port signed by `S3Presigner`, `S3_CORS_ALLOWED_ORIGINS` matches `APP_PUBLIC_BASE_URL` exactly, and Nginx forwards `Host $http_host` without rewriting URI/query. |
| Browser loses login session on HTTP localhost | Confirm `SESSION_COOKIE_SECURE=false` for plain HTTP localhost verification (must be `true` on HTTPS). |
| Large proxied upload returns `413` | Simple uploads max at `100 MiB` (`client_max_body_size 102m`); multipart proxied chunks max at `32 MiB`. |
| `403` on `/actuator/health` via Nginx | Expected by design. Probe inside the backend container instead: `docker compose -f compose.deploy.yaml exec backend wget -qO- http://127.0.0.1:8080/actuator/health`. |

---

## 10. Known Deployment Limitations

- **Single-server scope:** `InMemoryRateLimiter` lives inside one JVM process; horizontal scaling requires a shared limiter.
- **No built-in observability stack:** Logs go to stdout/stderr; wire centralized log shipping, disk-space alerts, and `FAILED` background-job monitoring before production.
- **Manual TLS renewal:** Certificate issuance/renewal and Nginx reload (`nginx -s reload`) are outside Compose.
- **Local HTTP tests ≠ production:** Loopback HTTP verification does not substitute for HTTPS, real DNS, external firewall rules, off-host backups, or load/soak testing.
