# Sanitaryware CRM — Complete System Architecture Blueprint

**Baseline Verified Commit:** `3215a64` (`main` — PR #28 `chore/release-p1-p2-hardening`)  
**Verification Date:** 2026-12-02  
**Scope:** End-to-end architecture across Spring Boot 3.2.2 API (`backend/`), React 18 Web Portal (`frontend/`), React Native 0.88.1 / Expo SDK 58 Swiss Ceramic v2 Mobile App (`mobile/`), MySQL/H2 + Flyway (`V1`–`V21`), Docker/Nginx/CI (`docker-compose.*.yml`, `.github/workflows/ci.yml`), and Playwright E2E Suite (`automation-tests/`).

---

## 1. High-Level System Topology & Integration Architecture

```mermaid
flowchart LR
    subgraph Clients["Client Layer"]
        WEB["React 18 + Vite Web Portal (:5173 dev / Nginx 1.27 prod)"]
        PORTAL["Public Quotation Portal (/portal/quotations/:token)"]
        MOB["Expo SDK 58 / React Native 0.88.1 App (Swiss Ceramic v2 Android)"]
    end

    subgraph Edge["Gateway & Security Layer"]
        NGX["Nginx Reverse Proxy (/api -> backend:8081, /uploads, /healthz)"]
        SEC["Spring Security Filter Chain (Stateless JWT + CORS + SecurityHeaders)"]
        RL["Rate Limiters (LoginRateLimiter 5/15m, PortalRateLimiter 60/1m)"]
        REV["TokenRevocationService (RevokedToken DB Backlist)"]
    end

    subgraph Core["Spring Boot 3.2.2 Application Layer"]
        CTRL["23 REST Controllers (@PreAuthorize RBAC)"]
        SVC["Service Layer (Pessimistic Locks, InventoryService, FinancialConsistency)"]
        PDF["CatalogPdfImportService + CatalogJobService (PDFBox Spatial Pipeline)"]
        GEN["PdfGeneratorService (iText 8 Quotes & Tax Invoices + QR Code)"]
        NOTIF["NotificationScheduledTasks & WhatsAppServiceImpl (Twilio)"]
    end

    subgraph Data["Persistence & Storage Layer"]
        DB[("MySQL 8.0/8.4 (prod/staging) | H2 MySQL-Mode (dev/qa)")]
        FLY["Flyway Schema Migrations (db/migration + db/h2 V1..V21)"]
        FS[("File Storage (./uploads or /app/uploads)")]
        ASYNC[("Mobile Local Storage (SecureStore JWT + AsyncStorage Offline Outbox & Theme)")]
    end

    WEB -->|Axios + Bearer JWT| NGX
    PORTAL -->|Unauthenticated Token URL| NGX
    MOB -->|Axios 20s/180s FormData| SEC
    MOB <--> ASYNC
    NGX --> SEC
    SEC --> RL --> REV --> CTRL
    CTRL --> SVC
    CTRL --> PDF
    SVC --> GEN
    SVC --> NOTIF
    SVC --> DB
    PDF --> FS
    FLY --> DB
```

### Runtime & Deployment Boundaries

| Tier | Component | Runtime / Build Stack | Entry / Config File |
| :--- | :--- | :--- | :--- |
| **Backend API** | `sanitaryware-crm` | Java 17, Spring Boot 3.2.2, Maven, PDFBox, iText | [`application.properties`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/resources/application.properties), [`application-prod.properties`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/resources/application-prod.properties) |
| **Web Frontend** | React Admin + Public Portal | React 18, Vite, TailwindCSS, Zustand, Axios, Lucide | [`App.jsx`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/frontend/src/App.jsx), [`vite.config.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/frontend/vite.config.js), [`api.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/frontend/src/services/api.js) |
| **Mobile App** | Swiss Ceramic v2 (`v2.0.0-swiss`) | React Native 0.88.1, Expo SDK 58 (`~58.0.23`), React 19.3.0 | [`package.json`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/mobile/package.json), [`app.json`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/mobile/app.json), [`eas.json`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/mobile/eas.json) |
| **Database** | Relational Store + Versioning | MySQL 8.x (`MySQL8Dialect`), H2 (`qa`/`dev`), Flyway `V1`–`V21` | [`V1__Initial_Schema.sql`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/resources/db/migration/V1__Initial_Schema.sql) |
| **Containers** | Multi-stage Docker & Compose | `backend/Dockerfile` (`crm` non-root), `frontend/Dockerfile` (`nginx:1.27`) | [`docker-compose.prod.yml`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/docker-compose.prod.yml), [`nginx.prod.conf`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/frontend/nginx.prod.conf) |
| **E2E Suite** | Automated Multi-Layer QA | Node.js Playwright (Desktop Chrome, Pixel 5, iPhone 13) | [`playwright.config.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/automation-tests/playwright.config.js) |

---

## 2. Database Schema & Entity-Relationship Architecture (24 Entities, `V1`–`V21`)

All schema evolution uses strict dual-dialect Flyway migrations (`db/migration/` for MySQL and `db/h2/` for H2 `qa`/`dev` parity), with Hibernate configured as `ddl-auto=validate` in `qa` and `prod`.

### Flyway Migration Inventory (`V1`–`V21`)

| Version | Migration File | Responsibility |
| :--- | :--- | :--- |
| `V1` | `V1__Initial_Schema.sql` | Core tables: `users`, `categories`, `brands`, `products`, `product_images`, `customers`, `quotations`, `quotation_items`, `orders`, `order_items`, `payments`, `distributors`, `purchase_orders`, `purchase_order_items`, `distributor_payments`, `system_settings` |
| `V2` | `V2__Normalize_And_Unique_Customer_Phone.sql` | Normalizes & enforces unique customer `phone_number` (`uk_customers_phone_number`) |
| `V3`–`V6` | `V3`, `V4`, `V5`, `V6` | Barcode/HSN/GST catalog fields, search indexes, PO item tax & sales tax snapshots |
| `V7`–`V9` | `V7`, `V8`, `V9` | `audit_logs`, `revoked_tokens` (logout blacklist), `bootstrap_lock` (initial ADMIN setup lock) |
| `V10`–`V12` | `V10`, `V11`, `V12` | Metadata & availability flags, `payment_requests` idempotency store, `quotations.share_token` |
| `V13`–`V16` | `V13`, `V14`, `V15`, `V16` | Performance indexes, `catalog_versions` & `product_price_history`, `reminder_logs`, category lead time |
| `V17` | `V17__Critical_Integrity_Constraints.sql` | Check constraints: `mrp > 0`, `selling_price <= mrp`, `stock_quantity >= 0`, `payments.amount > 0`, `purchase_orders.version` |
| `V18`–`V21` | `V18`, `V19`, `V20`, `V21` | Password reset tokens, product `bin_location`, `notification_dispatch_logs`, `quotations.version` |

### Core Entity-Relationship Diagram

```mermaid
erDiagram
    USERS ||--o{ QUOTATIONS : "created_by"
    USERS ||--o{ ORDERS : "created_by"
    USERS ||--o{ PAYMENTS : "received_by"
    USERS ||--o{ DISTRIBUTOR_PAYMENTS : "paid_by"
    CATEGORIES ||--o{ CATEGORIES : "parent_id"
    CATEGORIES ||--o{ PRODUCTS : "category_id"
    BRANDS ||--o{ PRODUCTS : "brand_id"
    BRANDS ||--o{ CATALOG_VERSIONS : "brand_id"
    PRODUCTS ||--o{ PRODUCT_IMAGES : "product_id (cascade)"
    PRODUCTS ||--o{ PRODUCT_PRICE_HISTORY : "product_id"
    CUSTOMERS ||--o{ QUOTATIONS : "customer_id"
    CUSTOMERS ||--o{ ORDERS : "customer_id"
    QUOTATIONS ||--o{ QUOTATION_ITEMS : "quotation_id (cascade)"
    QUOTATIONS ||--o| ORDERS : "quotation_id"
    QUOTATION_ITEMS }o--|| PRODUCTS : "product_id"
    ORDERS ||--o{ ORDER_ITEMS : "order_id (cascade)"
    ORDERS ||--o{ PAYMENTS : "order_id"
    ORDER_ITEMS }o--|| PRODUCTS : "product_id"
    DISTRIBUTORS ||--o{ PURCHASE_ORDERS : "distributor_id"
    DISTRIBUTORS ||--o{ DISTRIBUTOR_PAYMENTS : "distributor_id"
    PURCHASE_ORDERS ||--o{ PURCHASE_ORDER_ITEMS : "purchase_order_id (cascade)"
    PURCHASE_ORDERS ||--o{ DISTRIBUTOR_PAYMENTS : "purchase_order_id"
    PURCHASE_ORDER_ITEMS }o--|| PRODUCTS : "product_id"
```

---

## 3. Backend Security, RBAC Matrix & Controller Inventory (23 Controllers)

Authentication is handled by [`JwtAuthenticationFilter`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/java/com/sanitaryware/crm/security/JwtAuthenticationFilter.java) (`OncePerRequestFilter`) + [`JwtTokenProvider`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/java/com/sanitaryware/crm/security/JwtTokenProvider.java) (HS256 signed JWT, `@PostConstruct` enforces `secret.trim().length() >= 32` and `expiration > 0`, default `86400000ms` = 24h) paired with `TokenRevocationService` (`revoked_tokens` table, returns HTTP `503` if DB access fails during auth).

```mermaid
sequenceDiagram
    participant C as Client (Web/Mobile)
    participant F as JwtAuthenticationFilter
    participant R as LoginRateLimiter (5 req / 15m)
    participant A as AuthController
    participant T as TokenRevocationService

    C->>A: POST /api/auth/login
    A->>R: checkAllowed(key)
    A-->>C: 200 JWT + UserProfile (or recordFailure -> 429 on limit)
    C->>F: GET /api/orders (Authorization: Bearer JWT)
    F->>F: Verify HMAC signature & expiry (JwtTokenProvider)
    F->>T: isRevoked(jwt)
    T-->>F: false
    F->>F: Load UserDetails & check enabled/unlocked -> SecurityContext
    C->>A: POST /api/auth/logout
    A->>T: Store JWT in revoked_tokens -> 204 No Content
    C->>F: Replay revoked JWT -> rejected (401 Unauthorized)
```

### Complete Controller & Role-Based Access Control Matrix

| # | Controller | Base Route | Enforced `@PreAuthorize` Policies |
| :--- | :--- | :--- | :--- |
| 1 | `AuthController` | `/api/auth` | Login/Register/Reset public (`LoginRateLimiter`); `/me`, `/logout`, `/change-password` require `isAuthenticated()` |
| 2 | `HealthCheckController` | `/api/health` | Public (`GET /api/health` runs `SELECT 1`, returns `200 UP` or `503 DOWN`) |
| 3 | `CustomerPortalController` | `/api/portal` | Public tokenized (`PortalRateLimiter`: 60 req/min default; trusted-proxy `X-Forwarded-For` support) |
| 4 | `DashboardController` | `/api/dashboard` | `ADMIN`, `MANAGER`, `SALES`, `WAREHOUSE` |
| 5 | `ProductController` | `/api/products` | Read/Barcode/Search: All 4 roles; Stock `PATCH`: `ADMIN`, `MANAGER`, `WAREHOUSE`; CRUD & PDF Import: `ADMIN`, `MANAGER`; Clear All: `ADMIN` |
| 6 | `BrandController` | `/api/brands` | Reads: Authenticated (`GET /{id}/catalog` protected); Create/Update/Delete/Upload Catalog: `ADMIN`, `MANAGER` |
| 7 | `CatalogVersionController` | `/api` | Version history & rollback: `ADMIN`, `MANAGER` |
| 8 | `CategoryController` | `/api/categories` | Reads: Authenticated; Create/Update/Delete: `ADMIN`, `MANAGER` |
| 9 | `CustomerController` | `/api/customers` | `ADMIN`, `MANAGER`, `SALES` (`WAREHOUSE` blocked `403`) |
| 10 | `QuotationController` | `/api/quotations` | Create/Read/PDF/BOQ Import/Status: `ADMIN`, `MANAGER`, `SALES`; Update/Delete restricted to `ADMIN`, `MANAGER` on write/delete paths |
| 11 | `OrderController` | `/api/orders` | List/Detail/Create/Convert/Invoice PDF: `ADMIN`, `MANAGER`, `SALES` (`WAREHOUSE` can view/list & update status); Delete: `ADMIN`, `MANAGER` |
| 12 | `PaymentController` | `/api/payments` | Create/List/Order-payments: `ADMIN`, `MANAGER`, `SALES`; Delete receipt: `ADMIN`, `MANAGER` |
| 13 | `DistributorController` | `/api/distributors` | `ADMIN`, `MANAGER` |
| 14 | `PurchaseOrderController` | `/api/purchase-orders` | `ADMIN`, `MANAGER` |
| 15 | `DistributorPaymentController` | `/api/distributor-payments` | `ADMIN`, `MANAGER` |
| 16 | `InventoryAnalyticsController` | `/api/inventory-analytics` | `ADMIN`, `MANAGER`, `WAREHOUSE` |
| 17 | `ReportController` | `/api/reports` | `ADMIN`, `MANAGER` |
| 18 | `AuditLogController` | `/api/audit-logs` | `ADMIN`, `MANAGER` |
| 19 | `NotificationController` | `/api/notifications` | `ADMIN`, `MANAGER` |
| 20 | `ReminderAutomationController` | `/api/automation/reminders` | `ADMIN`, `MANAGER`, `SALES` |
| 21 | `FileUploadController` | `/api/files` | `ADMIN`, `MANAGER` |
| 22 | `SystemSettingsController` | `/api/settings` | Read: `ADMIN`, `MANAGER`, `SALES`; Update: `ADMIN` |
| 23 | `UserManagementController` | `/api/users` | `ADMIN` only |

---

## 4. Transactional State Machines, Concurrency & Financial Integrity

Critical mutating flows acquire **pessimistic write locks (`PESSIMISTIC_WRITE`) in deterministic ascending product-ID order** via [`InventoryService`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/java/com/sanitaryware/crm/service/InventoryService.java) (`TreeMap` ordering prevents deadlocks) and validate ledger-vs-aggregate parity via [`FinancialConsistencyService`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/java/com/sanitaryware/crm/service/FinancialConsistencyService.java).

### Order, Quotation, Purchase Order & Payment Lifecycles

```mermaid
stateDiagram-v2
    direction LR
    state "Order Lifecycle (OrderStateValidator)" as ORD {
        [*] --> PENDING: createOrder
        [*] --> CONFIRMED: QuickSale / createOrder(CONFIRMED)
        PENDING --> CONFIRMED: reserveStock
        CONFIRMED --> PROCESSING
        PROCESSING --> READY_TO_SHIP
        READY_TO_SHIP --> SHIPPED
        SHIPPED --> DELIVERED: Terminal
        PENDING --> CANCELLED: No payments
        CONFIRMED --> CANCELLED: Restore stock (if unpaid)
        PROCESSING --> CANCELLED: Restore stock (if unpaid)
        READY_TO_SHIP --> CANCELLED: Restore stock (if unpaid)
        SHIPPED --> CANCELLED: Restore stock (if unpaid)
        DELIVERED --> [*]: No edits / no cancel
        CANCELLED --> [*]: Terminal (no revive)
    }

    state "Quotation Lifecycle" as QTN {
        [*] --> DRAFT
        DRAFT --> SENT
        DRAFT --> ACCEPTED: Portal Accept / Status API
        SENT --> ACCEPTED: Portal Accept
        ACCEPTED --> CONVERTED: POST /orders/from-quotation/{id}
        DRAFT --> REJECTED
        DRAFT --> EXPIRED
        REJECTED --> [*]: Portal Accept -> 409 Conflict
        CONVERTED --> [*]: Dup convert / Delete -> Conflict
    }

    state "Purchase Order Lifecycle" as PO {
        [*] --> PO_DRAFT: DRAFT
        PO_DRAFT --> PO_ORDERED: ORDERED / SUBMITTED
        PO_ORDERED --> PO_RECEIVED: receivePurchaseOrder() -> Stock +qty, DistBalance +total
        PO_DRAFT --> PO_RECEIVED: Direct receive on create
        PO_RECEIVED --> [*]: Re-receive -> 409 Conflict
        PO_DRAFT --> PO_CANCELLED: CANCELLED
    }
```

### Financial Safety Guarantees

- **Payment Idempotency ([`PaymentIdempotencyService`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/java/com/sanitaryware/crm/service/PaymentIdempotencyService.java)):** Validates `Idempotency-Key` (`[A-Za-z0-9._:-]{8,128}`), SHA-256 hashes key & serialized intent payload inside `payment_requests`. Replaying the identical key returns the cached receipt JSON; reusing the key with altered payload returns `409 Conflict`; replaying after receipt deletion returns `409 Conflict`.
- **Ledger Reconciliation ([`FinancialConsistencyService`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/java/com/sanitaryware/crm/service/FinancialConsistencyService.java)):** Locks owning `Order` / `PurchaseOrder`, sums `Payment` / `DistributorPayment` ledger rows under lock, and throws `ConflictException` if `paidAmount != sum(payments)` or `balanceAmount != total - sum(payments)` or `sum(payments) > total`.
- **Receipt & Stock Guards:**
  - `PaymentServiceImpl`: rejects non-positive amounts (`400`), overpayments exceeding `balanceAmount` (`400`), and deletes on `DELIVERED` orders (`409`).
  - `OrderServiceImpl`: blocks `CANCELLED` transitions if `paidAmount > 0` (`400`), and blocks all transitions out of terminal `DELIVERED` or `CANCELLED`.
  - `GlobalExceptionHandler`: masks internal stack traces from HTTP `4xx`/`5xx` payloads in all responses and includes explicit `406 Not Acceptable` content-negotiation handling.

---

## 5. PDF Catalogue Spatial Extraction & Preview-Confirm Pipeline

[`CatalogPdfImportService`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/java/com/sanitaryware/crm/service/CatalogPdfImportService.java) paired with [`CatalogJobService`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/backend/src/main/java/com/sanitaryware/crm/service/CatalogJobService.java) (4-thread executor + SSE / polling progress + SHA-256 preview-to-import confirmation gate):

```mermaid
flowchart TD
    U["Upload Brand PDF (Web/Mobile)"] --> PREV["POST /api/products/bulk-catalog-preview-async"]
    PREV --> TMP["Buffer Temp PDF + Spawn Executor Job (jobId)"]
    TMP --> PARSE["PDFBox Row & HSN Parser + TextPosition Bounds"]
    PARSE --> CROP["Spatial Canvas Cropping & Thumbnail Compression (maxDim, JPEG 0.80)"]
    PARSE --> GUARD["Validate MRP > 0 & Detect Cross-Brand SKU Conflicts"]
    CROP --> DTO["CatalogImportPreviewResponse (sha256, createCount, updateCount, conflictCount, items)"]
    GUARD --> DTO
    DTO -->|User Reviews Counts & Selects SKUs| IMP["POST /api/products/bulk-catalog-upload-async (previewSha256, confirmed=true)"]
    IMP --> HASH["MessageDigest.isEqual(currentSha256, reviewedSha256) (409 on change)"]
    HASH --> VER["Create CatalogVersion + Upsert Products + Save ProductImage + Track ProductPriceHistory"]
    VER --> RES["BulkUploadResponse (createdCount, updatedCount, imagesLinkedCount)"]
```

- **Catalog Rollback & Price Audit:** Every confirmed import creates a `CatalogVersion` snapshot linked to `Brand`, records SKU unit MRP changes into `ProductPriceHistory`, and binds extracted JPEG crops to `ProductImage`.

---

## 6. Web Portal Architecture (`frontend/`)

- **Routing & Code Splitting ([`App.jsx`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/frontend/src/App.jsx)):** Lazy-loaded React pages (`37` page/modal modules under `frontend/src/pages/`), wrapped inside `ErrorBoundary`, `Suspense`, and `ProtectedRoute` (`allowedRoles` per route). Unmatched routes render `NotFoundPage`.
- **State Management:** Zustand [`authStore.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/frontend/src/store/authStore.js) manages `user` and `isAuthenticated` synchronized via `sessionStorage` and `authService.onLogout` listeners.
- **HTTP Client ([`api.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/frontend/src/services/api.js)):** Axios (`timeout: 30000ms`), automatic `Authorization: Bearer` injection, Blob error JSON decoding, and automatic `401` logout/redirect (excluding `/auth/login` and `/portal/`).
- **Modules:** Dashboard, Customers (`RETAIL`/`CONTRACTOR`/`BUILDER`), Products + Variant Matrix View + Bulk Import + Brand Catalog History/Rollback, Categories, Brands, Distributors, Purchase Orders (+ Back-to-Back PO modal), Distributor Payments, Quotations (+ BOQ Import + WhatsApp Share + Public Customer Portal), Orders (+ Tax Invoice PDF), Payments, Financial Reports (Sales, GST, Aging, Dead Stock, Brand Margins), Audit Logs, Users (`ADMIN`), Company Settings, Profile.

---

## 7. Mobile Architecture — Swiss Ceramic v2 (`mobile/`)

- **Navigation ([`AppNavigator.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/mobile/src/navigation/AppNavigator.js)):**
  - **Root Stack:** Authenticated 18-screen Stack vs `LoginScreen`.
  - **Bottom Tabs (5):** `Home` (`DashboardScreen`), `Quick Sale` (`QuickSaleScreen` with live `quickSaleCart` item badge), `Products` (`ProductsScreen`), `Customers` (`CustomersScreen`), `More` (`MoreNavigator`).
  - **`MoreStack` (9 screens):** `MoreMenu` (`ModuleMenuScreen`), `ModuleList`, `Distributors`, `Notifications`, `Reports`, `StockReceive`, `PaymentLedger`, `ProfileSettings`, `OfflineSync`.
- **Swiss Ceramic v2 Theme System ([`ThemeContext.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/mobile/src/context/ThemeContext.js), [`tokens.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/mobile/src/theme/tokens.js)):** Dual palette (`lightPalette` `#F8FAFC` / `#0F766E` teal vs `darkPalette` `#0B1120` obsidian / `#14B8A6` luminous teal) persisted under AsyncStorage key `@crm_theme_mode`.
- **Offline Outbox & Cache ([`offlineSyncManager.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/mobile/src/utils/offlineSyncManager.js)):** Manages cached product/customer snapshots and queued offline quotation drafts (`PENDING_SYNC -> SYNCING -> SYNCED | SYNC_ERROR | CONFLICT | MAX_RETRIES_EXCEEDED` after 5 attempts).
- **Counter POS & Distributor Invoice:** `QuickSaleScreen` (`UPI`, `Cash`, `Card`, `Bank`, `Credit`) with Barcode/SKU lookup, CGST/SGST tax breakdown, `GstInvoiceModal` PDF download (`FileSystem.downloadAsync` to app sandbox + `/sdcard/Download/`) and WhatsApp `wa.me/91...` deep link; `DistributorInvoiceModal` creates distributor POs and receives stock in-place.
- **Role-Based Mobile UI ([`roleAccess.js`](file:///c:/Users/cbudd/OneDrive/Desktop/Workspace/SanitarywareStoreApp/mobile/src/utils/roleAccess.js)):** Dynamically adapts Dashboard KPIs (`Executive Command` vs `Warehouse Fulfillment`), hides restricted `More` modules for `WAREHOUSE`/`SALES`, and displays explicit `Access Restricted` guards on restricted tabs.
