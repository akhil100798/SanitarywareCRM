# Sanitaryware CRM — Production Operations Runbook

**Target Environments:** Staging & Production  
**Document Version:** 1.3.0  
**Last Updated:** November 2026  
**Audience:** DevOps Engineers, System Administrators, Site Reliability Engineers  

---

## 1. Architecture Overview

Sanitaryware CRM in production runs as a containerized stack:
- **Web Tier (Port 80/443)**: Multi-stage Nginx 1.27 Alpine container enforcing HTTPS, HSTS, secure headers, and static SPA asset caching.
- **Application Tier (Port 8081)**: Java 17 Spring Boot 3.2.12 REST API container running as an unprivileged `crm` user with loopback binding (`127.0.0.1:8081`).
- **Database Tier (Port 3306)**: Managed MySQL 8.4 instance with Flyway dual-dialect schema migrations and SSL transport.
- **Cache & Rate Limiting (Port 6379)**: Pluggable distributed Redis store (`RATE_LIMITER_STORE=redis`) or high-performance sliding-window in-memory fallback.

---

## 2. First-Time Production Deployment

### Step 2.1 — Server Preparation & Environment File
1. Clone the repository into `/opt/sanitaryware-crm`:
   ```bash
   git clone https://github.com/akhil100798/SanitarywareCRM.git /opt/sanitaryware-crm
   cd /opt/sanitaryware-crm
   ```
2. Copy the production environment template:
   ```bash
   cp .env.example .env
   chmod 600 .env
   ```
3. Populate `.env` with strong production credentials:
   - `JWT_SECRET`: Generate via `openssl rand -base64 48` (min 32 chars).
   - `DATABASE_URL`: Managed MySQL endpoint with `sslMode=VERIFY_IDENTITY`.
   - `DATABASE_USERNAME` & `DATABASE_PASSWORD`.
   - `CORS_ALLOWED_ORIGIN_PATTERNS`: Exact HTTPS FQDNs (e.g. `https://crm.yourcompany.com`).
   - `APP_BOOTSTRAP_SECRET`: Configure this as a secret environment variable on the Render backend before the first admin registration. While the user table is empty, `/api/auth/register` requires the matching `X-Bootstrap-Secret` header. Keep it unset in dev/qa; after the first admin exists, the secret is no longer used for registration.

### Step 2.2 — Production Integration Environment Variables

Configure variables in the hosting service that consumes them. Keep secret values in Render/Vercel environment settings or an approved secret manager; never add live values to this runbook or a committed `.env` file.

| Service / feature | Environment variables | Notes |
| --- | --- | --- |
| Backend database and authentication (Render) | `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `JWT_SECRET`, `CORS_ALLOWED_ORIGIN_PATTERNS`, `APP_BOOTSTRAP_SECRET` | Required for production. Use the JDBC MySQL URL, a strong random JWT secret, exact Vercel origin(s), and a strong bootstrap secret for initial admin registration. |
| Initial platform administrator (Render) | `APP_SUPER_ADMIN_USERNAME`, `APP_SUPER_ADMIN_PASSWORD`, `APP_SUPER_ADMIN_EMAIL` | `APP_SUPER_ADMIN_USERNAME` and `APP_SUPER_ADMIN_PASSWORD` are required for the first `SUPER_ADMIN`; email is recommended and otherwise defaults to `<username>@platform.local`. The production initializer only creates the account if no `SUPER_ADMIN` exists. Remove the bootstrap password from the service environment after verifying the account and retain the credentials in the approved secret manager. |
| Backend error tracking (Render) | `SENTRY_DSN`, `SENTRY_ENVIRONMENT`, `APP_RELEASE`, `SENTRY_TRACES_SAMPLE_RATE` | `SENTRY_DSN` enables backend reporting; the remaining values are optional labels/tuning. |
| Frontend error tracking (Vercel) | `VITE_SENTRY_DSN`, `VITE_APP_RELEASE` | `VITE_SENTRY_DSN` is a public client DSN, not an auth token. Set it in the Vercel project and redeploy. |
| Frontend and mobile API URL | `VITE_API_URL` or `VITE_API_BASE_URL`; `EXPO_PUBLIC_API_BASE_URL` | Set the web API origin/base URL to the Render API. Mobile builds require the public API URL at build time. |
| WhatsApp Cloud API (Render) | `WHATSAPP_API_TOKEN`, `WHATSAPP_PHONE_NUMBER_ID`, `WHATSAPP_API_VERSION`, `WHATSAPP_API_BASE_URL`, `WHATSAPP_WEBHOOK_VERIFY_TOKEN`, `WHATSAPP_APP_SECRET` | Meta Cloud credentials. The version and base URL default to the supported Graph API values; set webhook values when webhooks are enabled. |
| WhatsApp via Twilio (Render, optional fallback) | `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_WHATSAPP_NUMBER` | Configure all three to enable the Twilio provider. |
| Cloudflare R2 files (Render, optional) | `STORAGE_PROVIDER=r2`, `R2_ENDPOINT`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`, `R2_BUCKET_NAME` | Set all four R2 credentials/locations together when R2 storage is enabled. Keep the secret access key private. |
| SMTP notifications (Render, optional) | `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | Configure an SMTP relay and its credentials. The application defaults to Gmail SMTP on port 587. |
| Resend password-reset email (Render, optional) | `RESEND_API_KEY`, `RESEND_FROM_EMAIL` | When configured, Resend is used for password-reset email. `RESEND_FROM_EMAIL` must be a verified sender. |
| Redis rate limiting/cache (Render, optional) | `RATE_LIMITER_STORE=redis`, `CACHE_PROVIDER=redis`, `SPRING_DATA_REDIS_HOST`, `SPRING_DATA_REDIS_PORT`, `SPRING_DATA_REDIS_USERNAME`, `SPRING_DATA_REDIS_PASSWORD` | Configure a reachable Redis service and credentials before selecting Redis. Otherwise keep the in-memory/Caffeine defaults. |

For container deployments, use the equivalent names in `.env` or the orchestration environment. `SERVER_PORT`, `FILE_UPLOAD_DIR`, multipart limits, TLS paths, and database-container variables are documented in `.env.example` and the deployment-specific runbooks.

### Step 2.2.1 — Multi-Tenant Store Onboarding and Category Discounts

1. In the Render backend environment, set `APP_SUPER_ADMIN_USERNAME`, `APP_SUPER_ADMIN_PASSWORD`, and `APP_SUPER_ADMIN_EMAIL` before the first production startup. The bootstrapper is enabled only by the `prod` profile, hashes the password, and creates a platform-level `SUPER_ADMIN` with no store assignment when one does not already exist. Verify that the account can sign in, then remove `APP_SUPER_ADMIN_PASSWORD` from the runtime environment.
2. Sign in as the `SUPER_ADMIN` and create each tenant through `POST /api/platform/stores`. Supply a unique store `code` and `name`, plus the initial owner's `ownerUsername`, `ownerEmail`, `ownerPassword`, and `ownerFullName`. Store creation also initializes that tenant's system settings and creates its first `ADMIN` owner. Keep each owner's initial password in the approved secret manager and deliver it through the organization's secure onboarding process.
3. Have each owner sign in with the store owner's account. API requests are scoped from the authenticated user's store membership and JWT. Do not use a caller-supplied `storeId` or `X-Store-Id` header to switch tenant context.
4. In each store, create brands and the product categories used by its catalog. To define a category discount, create a rule from the Discounts page or call `POST /api/discount-rules` with that store's `categoryId`, `discountPercent`, `maxDiscountPercent`, optional effective dates, `isActive`, and optional notes. Category-only rules apply to products in that category and inherited child categories. The rule and referenced category must belong to the signed-in store.
5. Check the applicable rule before quoting or selling with `GET /api/discount-rules/resolve?productId=<id>&customerId=<id>`. The response includes the recommended percentage, maximum cap, matched scope, and rule ID. `SALES` users cannot exceed the cap; `ADMIN` and `MANAGER` overrides are recorded in the audit log.
6. To suspend a tenant, a `SUPER_ADMIN` can call `PATCH /api/platform/stores/{storeId}/status` with `{"active":false}`. The backend blocks that store's login, refresh, and existing JWT requests while leaving other stores active. Reactivate it with `{"active":true}` after resolving the account issue.

### Step 2.3 — TLS Certificate Configuration (Let's Encrypt / Commercial)
The container provides internal self-signed certificates out-of-the-box. To deploy real trusted certificates:

1. Obtain certificates using Certbot:
   ```bash
   certbot certonly --standalone -d crm.yourcompany.com
   ```
2. Link or copy the full chain and private key into `/opt/sanitaryware-crm/certs`:
   ```bash
   mkdir -p ./certs
   cp /etc/letsencrypt/live/crm.yourcompany.com/fullchain.pem ./certs/tls.crt
   cp /etc/letsencrypt/live/crm.yourcompany.com/privkey.pem ./certs/tls.key
   chmod 600 ./certs/tls.key
   ```
3. Mount the certificate volume in `docker-compose.prod.yml` under `frontend`:
   ```yaml
   volumes:
     - ./frontend/nginx.prod.conf:/etc/nginx/conf.d/default.conf:ro
     - ./certs/tls.crt:/etc/nginx/certs/tls.crt:ro
     - ./certs/tls.key:/etc/nginx/certs/tls.key:ro
   ```

### Step 2.4 — Build & Launch Containers
```bash
docker compose -f docker-compose.prod.yml build
docker compose -f docker-compose.prod.yml up -d
```
Verify container health:
```bash
docker compose -f docker-compose.prod.yml ps
```

---

## 3. Health Checks & Observability

### 3.1 — Application Health Endpoints
- **Nginx Ingress Health**:
  ```bash
  curl -k https://127.0.0.1/healthz
  # Expected output: 200 "ok"
  ```
- **Backend Spring Boot Health Check**:
  ```bash
  curl http://127.0.0.1:8081/api/health
  # Expected JSON: {"status":"UP","timestamp":...}
  ```
- **Actuator Health Probe (Detailed)**:
  ```bash
  curl http://127.0.0.1:8081/actuator/health
  # Expected JSON: {"status":"UP","groups":["liveness","readiness"]}
  ```

### 3.2 — Prometheus Metrics Endpoint
Spring Boot Actuator exports Prometheus metrics at `/actuator/prometheus`.  
This endpoint is restricted to authenticated `ADMIN` users:
```bash
curl -H "Authorization: Bearer <ADMIN_JWT_TOKEN>" https://crm.yourcompany.com/actuator/prometheus
```
Key Prometheus metrics to alert on:
- `http_server_requests_seconds_count` & `http_server_requests_seconds_max`: API latency.
- `jvm_memory_used_bytes` / `jvm_memory_max_bytes`: JVM heap headroom.
- `hikaricp_connections_active` / `hikaricp_connections_max`: Database connection pool saturation.
- `rate_limit_429_hits`: Rate limiting threshold triggers.

---

## 4. Automated Database Backup & Disaster Recovery

### 4.1 — Automated Backups via Cron
Backups are managed via `scripts/backup-db.sh`, which performs a compressed `mysqldump` with `--single-transaction`, creates a SHA-256 integrity checksum, and prunes files older than the retention threshold (default 14 days).

Add a nightly cron job on the production host (`crontab -e`):
```cron
# Run daily database backup at 02:00 UTC
0 2 * * * cd /opt/sanitaryware-crm && ./scripts/backup-db.sh >> /var/log/crm-db-backup.log 2>&1
```

Manual execution:
```bash
# Backup against container or host MySQL
./scripts/backup-db.sh
```

### 4.2 — Disaster Recovery Restore Procedure
Restoring requires the explicit confirmation flag `--yes` to prevent accidental overwrites.

```bash
# 1. Stop backend container to prevent write concurrency during restore
docker compose -f docker-compose.prod.yml stop backend

# 2. Execute restore with explicit confirmation flag
./scripts/restore-db.sh backups/sanitaryware_crm_20261124_020000.sql.gz --yes

# 3. Start backend and verify health
docker compose -f docker-compose.prod.yml start backend
curl http://127.0.0.1:8081/api/health
```

---

## 5. Staging Performance & Load Verification (`k6`)

Run the automated load test suite against the staging environment before any production release:

```bash
# 1. Install k6 (if not already installed)
# Ubuntu/Debian: sudo gpg -k && sudo apt-key ... && sudo apt-get install k6
# macOS: brew install k6

# 2. Run k6 load test script
k6 run \
  -e BASE_URL="https://staging.yourcompany.com" \
  -e ADMIN_USER="admin" \
  -e ADMIN_PASSWORD="your-staging-admin-password" \
  scripts/load-test/crm-smoke-load.js
```

### SLA Quality Gate Criteria:
- `http_req_failed{scenario:api_load}`: Must be `0.00%` (zero HTTP 5xx errors).
- `http_req_duration{scenario:api_load}`: `p(95) < 250ms`.
- `rate_limit_burst`: `p(95) < 500ms` with HTTP 429 rate limit triggers safely recorded.

---

## 6. Zero-Downtime Update & Fast Rollback Procedure

### 6.1 — Standard Release Deployment
```bash
# 1. Fetch latest release tag
git fetch --tags
git checkout tags/v1.3.0

# 2. Build and update containers with zero downtime
docker compose -f docker-compose.prod.yml build
docker compose -f docker-compose.prod.yml up -d --no-deps backend
docker compose -f docker-compose.prod.yml up -d --no-deps frontend

# 3. Verify health
docker compose -f docker-compose.prod.yml ps
curl -f http://127.0.0.1:8081/api/health
```

### 6.2 — Emergency Rollback to Previous Version
If any unhandled regression occurs post-deployment:
```bash
# 1. Checkout the previous stable release tag
git checkout tags/v1.2.0

# 2. Rebuild and restart containers
docker build -t sanitarywarecrm-backend:latest ./backend
docker build -t sanitarywarecrm-frontend:latest ./frontend
docker compose -f docker-compose.prod.yml up -d

# 3. In the event of schema incompatibility, restore the pre-deployment database backup:
./scripts/restore-db.sh backups/pre_deployment_v1.3.0.sql.gz --yes
docker compose -f docker-compose.prod.yml restart backend
```
