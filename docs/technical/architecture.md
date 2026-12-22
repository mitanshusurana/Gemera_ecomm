# Architecture

This file describes how the five deployables fit together: what runs where, how a request travels, how each
app authenticates callers, how the shop posts to the books, which jobs run on a timer, where settings come
from and how a merge reaches the servers.

Read these first. They are not repeated here:

- [README.md](../../README.md): layout and local commands.
- [AGENTS.md](../../AGENTS.md): conventions and the checks to run before finishing.
- [DEPLOYMENT_GUIDE.md](../../DEPLOYMENT_GUIDE.md): topology, env files, first deployment, bridge settings.
- [deploy/README.md](../../deploy/README.md): the two production VMs, backups, health alerts, memory.
- [docs/AUTOMATION.md](../AUTOMATION.md): the scheduled cloud sessions and the automation key.
- [docs/BACKEND_CONSOLIDATION.md](../BACKEND_CONSOLIDATION.md): the proposal to merge the two backends.

Per-app detail: [storefront.md](storefront.md), [admin.md](admin.md), [store-api.md](store-api.md),
[erp.md](erp.md). Table design: [docs/database/store-db.md](../database/store-db.md) and
[docs/database/erp-db.md](../database/erp-db.md).

## 1. System diagram

```mermaid
flowchart LR
  subgraph clients[Clients]
    shopper[Shopper browser]
    staff[Staff browser]
    acct[ERP user browser]
    crawlers[Search and shopping crawlers]
    auto[Scheduled cloud sessions]
  end

  subgraph edgehost[Edge host]
    ecaddy[Caddy]
    sf[Storefront SSR]
    erpui[ERP UI]
    erpapi[ERP API]
    erpdb[(ERP PostgreSQL)]
  end

  subgraph corehost[Core host]
    ccaddy[Caddy]
    api[Store API]
    admin[Admin SPA]
    storedb[(Store PostgreSQL)]
  end

  subgraph outside[Outside services]
    rzp[Razorpay]
    smtp[SMTP server]
    wa[WhatsApp Cloud API]
    sms[SMS provider]
    r2[Cloudflare R2]
    rates[Metal price and FX feeds]
    meta[Meta Graph API]
    gsp[e-invoice GSP]
    gstin[GSTIN lookup]
  end

  shopper -->|pages| ecaddy
  shopper -->|API calls| ccaddy
  shopper -->|checkout script| rzp
  staff -->|admin app and API calls| ccaddy
  acct -->|ERP UI and API calls| ecaddy
  crawlers -->|pages, robots.txt, sitemap| ecaddy
  crawlers -->|product feeds| ccaddy
  auto -->|automation key| ccaddy

  ecaddy --> sf
  ecaddy --> erpui
  ecaddy -->|api v1| erpapi
  erpapi --> erpdb
  sf -->|API calls during SSR| ccaddy

  ccaddy --> api
  ccaddy --> admin
  api --> storedb
  api -->|ERP bridge| ecaddy

  api --> rzp
  rzp -->|webhook| ccaddy
  api --> smtp
  api --> wa
  api --> sms
  api --> r2
  api --> rates
  api --> meta
  erpapi --> smtp
  erpapi --> gsp
  erpapi --> gstin
```

Notes on the diagram:

- Each host runs one Docker Compose stack: [deploy/edge/docker-compose.yml](../../deploy/edge/docker-compose.yml)
  and [deploy/core/docker-compose.yml](../../deploy/core/docker-compose.yml). Caddy is the only container
  with published ports on either host.
- The edge Caddyfile ([deploy/edge/Caddyfile](../../deploy/edge/Caddyfile)) sends the storefront host names to
  `frontend:4000`. On the ERP host name it sends `/api/v1/*` to `erp-backend:8000` and everything else to
  `erp-frontend:3000`.
- The core Caddyfile ([deploy/core/Caddyfile](../../deploy/core/Caddyfile)) sends `API_HOST` to `backend:8080`
  and `ADMIN_HOST` to `admin:80`, and imports extra site files from `sites/`.
- The edge stack also runs a one-shot `erp-migrate` container (`alembic upgrade head`). `erp-backend` starts
  only after it exits successfully.
- Outside services and the class that calls each one:

| Service | Called from | Purpose |
|---|---|---|
| Razorpay | [PaymentService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/PaymentService.java) (orders, refunds), [PaymentWebhookService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/PaymentWebhookService.java) (inbound webhook), [razorpay-checkout.service.ts](../../projects/storefront/src/app/services/razorpay-checkout.service.ts) (browser checkout script) | Online payment |
| SMTP | [EmailService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/EmailService.java), [mailer.py](../../projects/erp-backend/app/core/mailer.py) | Customer e-mail; ERP documents and reminders |
| WhatsApp Cloud API | [MetaWhatsAppProvider.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/notification/MetaWhatsAppProvider.java) | Template messages to customers |
| SMS (MSG91 Flow API or a generic HTTP endpoint) | [HttpSmsProvider.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/notification/HttpSmsProvider.java) | SMS to customers |
| Cloudflare R2 (S3 API) | [S3StorageServiceImpl.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/S3StorageServiceImpl.java); [CertificateService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/CertificateService.java) reads a stored certificate PDF back from the bucket's public address | Product photos, videos, repair photos, certificate reports |
| Metal spot price (provider chosen by the `metalRateProvider` setting: `GOLD_API_FREE` or `GOLDAPI_IO`) and USD/INR (two FX feeds, then the `usdRate` setting) | [MetalRateService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/MetalRateService.java) | Daily rate board and metal-rate pricing |
| Meta Graph API (Instagram and Facebook publishing) | [MetaSocialPublisher.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/social/MetaSocialPublisher.java) | Publishing approved social posts |
| e-invoice GSP (NIC IRP flow) | [nic_provider.py](../../projects/erp-backend/app/einvoice/nic_provider.py) | IRN and e-way bill for ERP sales invoices |
| GSTIN lookup | [parties.py](../../projects/erp-backend/app/api/v1/parties.py) (`GET /parties/gstin/{gstin}`) | Party details from a GSTIN |
| IP-to-currency lookup | [currency.service.ts](../../projects/storefront/src/app/services/currency.service.ts) | Browser only, after cookie consent: default display currency |

- Crawlers read two hosts. Shopping channels fetch `GET /api/v1/feeds/google.xml`,
  `/api/v1/feeds/facebook.csv` and `/api/v1/feeds/products.csv` from the store API
  ([FeedController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/FeedController.java)).
  Search engines read the server-rendered pages, `/robots.txt` and `/sitemap.xml` on the storefront host.
  [server.ts](../../projects/storefront/src/server.ts) builds `robots.txt` itself and answers `/sitemap.xml`
  by fetching `GET /api/v1/sitemap.xml` from the store API
  ([SitemapController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/SitemapController.java)).

## 2. Request flows

### Storefront page

1. The browser asks the edge host for a page. Caddy proxies to the `frontend` container.
2. [server.ts](../../projects/storefront/src/server.ts) (Express) answers `/robots.txt` and `/sitemap.xml`
   itself and serves files under `dist/browser` directly. Any other path goes to `AngularNodeAppEngine`. Every route is rendered on the server
   ([app.routes.server.ts](../../projects/storefront/src/app/app.routes.server.ts) sets `RenderMode.Server` for `**`).
3. During the render, Angular services call the store API with `HttpClient`. The base URL in the server bundle
   is the value of `SSR_API_URL` (or `API_URL` when that is unset), written in by
   [docker/env-subst.sh](../../docker/env-subst.sh) at container start. The server render has no
   `localStorage`, so these calls carry no token and see only public data.
4. The HTML is sent. The browser bundle hydrates (`provideClientHydration()` in
   [app.config.ts](../../projects/storefront/src/app/app.config.ts)) and from then on calls the API at
   `API_URL` directly. [AuthInterceptor](../../projects/storefront/src/app/interceptors/auth.interceptor.ts)
   adds `Authorization: Bearer <token>` when the customer is signed in. The API allows the storefront origin
   through `CORS_ALLOWED_ORIGINS`.
5. SSR only happens for host names listed in `NG_ALLOWED_HOSTS`. For any other `Host` header Angular falls
   back to client-side rendering (see the comment in `server.ts`).

### Admin action

1. The browser loads the admin SPA from the core host. It is static files behind nginx
   ([docker/nginx-custom.conf](../../docker/nginx-custom.conf)); unknown paths fall back to `index.html`.
2. The SPA calls the store API at `environment.apiUrl` with the staff JWT
   ([auth.interceptor.ts](../../projects/admin/src/app/interceptors/auth.interceptor.ts)).
3. [SecurityConfig.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/SecurityConfig.java)
   lets any staff role into `/api/v1/admin/**`. The controller method then demands its own permission key with
   `@PreAuthorize("@access.has('<key>')")`.
4. A 401 signs the user out in the SPA. A 403 is shown by the page; the session stays.

### ERP action

1. The browser loads the Next.js app from the ERP host name on the edge host.
2. Pages call relative URLs under `/api/v1` through the axios client in
   [lib/api.ts](../../projects/erp-frontend/src/lib/api.ts). Caddy sends those straight to `erp-backend`.
   Outside production the same path is served by the rewrite in
   [next.config.js](../../projects/erp-frontend/next.config.js) (`INTERNAL_BACKEND_URL`).
3. Each FastAPI endpoint depends on `get_current_user`
   ([security.py](../../projects/erp-backend/app/core/security.py)) and, for writes, on a role guard from
   [roles.py](../../projects/erp-backend/app/core/roles.py). Queries are scoped by the user's `company_id`.
4. A 401 clears the stored session and returns the browser to `/`, which is the login page.

## 3. Authentication and authorisation

### Store API: customers

- Login, registration, refresh and password reset live in
  [AuthController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AuthController.java)
  and [AuthService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/AuthService.java).
- The access token is an HS256 JWT built by
  [JwtUtils.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/JwtUtils.java). The subject
  is the e-mail and a `role` claim carries the role. It lives for `spring.security.jwt.expiration-ms`
  (24 hours in `application.yml`), signed with `JWT_SECRET`.
- [JwtAuthenticationFilter.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/JwtAuthenticationFilter.java)
  reads the `Authorization: Bearer` header, loads the user and skips authentication for a deactivated account.
- Refresh tokens are opaque UUIDs stored one per user
  ([RefreshTokenService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/RefreshTokenService.java)).
  A new sign-in rotates the row, so the newest sign-in holds the valid token. `POST /auth/logout` deletes it.
- Brute-force limits: [RateLimitingFilter.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/RateLimitingFilter.java)
  allows five requests a minute per client address on login, register and forgot-password. `AuthController`
  also counts login attempts per address and e-mail and answers 429 after five in a minute.
- The storefront keeps both tokens in `localStorage`
  ([auth.service.ts](../../projects/storefront/src/app/services/auth.service.ts)). On a 401 or 403 the
  interceptor calls `POST /auth/refresh` once and retries.

### Store API: staff roles and permission keys

- Roles are strings on `User.role`: `USER` (customer) and the staff roles `ADMIN`, `MANAGER`, `SALES`,
  `INVENTORY`, `ACCOUNTS`, `SUPPORT`.
- The permission keys and the role-to-key matrix are defined only in
  [StaffPermissions.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/StaffPermissions.java)
  (34 keys). `ADMIN` holds all; `MANAGER` holds all except `settings.write` and `staff.manage`.
- [AccessService.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/AccessService.java)
  is the `access` bean. Controllers call it as `@access.has('orders.write')` or `@access.hasAny(...)`.
- Enforcement has two layers: the URL rules in `SecurityConfig` and the `@PreAuthorize` on each method. Some
  endpoints outside `/admin/` are shared by customers and staff and branch in code on `access.has(...)`
  (see [store-api.md](store-api.md), "Endpoints that branch on the caller").
- The admin SPA mirrors the key list in
  [permissions.ts](../../projects/admin/src/app/core/permissions.ts) and reads the caller's keys from
  `GET /api/v1/auth/me/permissions`. This only hides screens; the API is the authority.
- Staff accounts are managed through
  [AdminStaffController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminStaffController.java)
  (`staff.manage`). The first `ADMIN` is created at start-up from `ADMIN_EMAIL` and `ADMIN_PASSWORD` by
  [DataInitializer.java](../../projects/store-api/src/main/java/com/jewelry/backend/config/DataInitializer.java).

### Store API: automation key

- [AutomationKeyFilter.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/AutomationKeyFilter.java)
  signs in a request whose `X-Automation-Key` header equals `AUTOMATION_API_KEY`, with the machine role
  `AUTOMATION`. The comparison is constant-time. A blank key disables the filter. A key shorter than 32
  characters stops the application at start-up.
- The role's permissions are fixed in `StaffPermissions`: `dashboard.read`, `orders.read`, `products.read`,
  `products.write`, `stock.read`, `leads.read`, `leads.write`, `social.write`.
- Three places exclude the role by name: `DELETE /api/v1/admin/leads/{id}`, and every endpoint of the
  certificate register (`/api/v1/admin/certificates`) and of the journal editor (`/api/v1/admin/journal`).
- What the key is used for is in [docs/AUTOMATION.md](../AUTOMATION.md).

### ERP

- `POST /api/v1/auth/login` ([auth.py](../../projects/erp-backend/app/api/v1/auth.py)) checks the bcrypt hash,
  inserts a row in `session_logs` and returns a JWT whose claims include the user id, company id and session id.
- `get_current_user` verifies the signature, issuer and expiry, loads the user and rejects a token whose
  session row has `logout_at` set. `POST /auth/logout` sets it. Changing the password ends the user's other
  sessions.
- Roles are the seven values the `users.role` CHECK allows: `owner`, `admin`, `accountant`,
  `production_manager`, `store_keeper`, `auditor`, `read_only`. [roles.py](../../projects/erp-backend/app/core/roles.py)
  groups them as `CAN_POST`, `CAN_MOVE_STOCK`, `CAN_AMEND` and `CAN_READ_FULL_AUDIT`. Endpoints apply them with
  `Depends(require(*CAN_POST))`.
- Users are managed through [users.py](../../projects/erp-backend/app/api/v1/users.py) by `owner` and `admin`.
  Nothing creates the first company or owner; see "ERP first user" in [deploy/README.md](../../deploy/README.md).
- The ERP UI stores the token under `caratloop_token` in `localStorage`
  ([auth.ts](../../projects/erp-frontend/src/lib/auth.ts)). `RequireAuth` and the Sidebar role filter are
  usability controls only.
- The bridge endpoints do not use a user JWT. They require `X-Api-Key` equal to `ECOMMERCE_API_KEY` and answer
  503 when the key is not configured.

## 4. Store API to ERP bridge

The store API never calls the ERP inside an order transaction. It writes an outbox row and a timer delivers it.

| Event type (`ErpSyncEvent`) | Queued by | Trigger | ERP endpoint |
|---|---|---|---|
| `SALE` (order) | `InvoiceService` via `ErpSyncService.enqueueSale` | Tax invoice issued for a paid order (a web order or a counter sale), or a dispatched cash-on-delivery order | `POST /api/v1/integrations/ecommerce/sales` |
| `SALE` (repair service invoice) | `InvoiceService` via `enqueueServiceInvoice` | Service invoice issued for a repair job | `POST /api/v1/integrations/ecommerce/sales` |
| `CREDIT_NOTE` (order refund) | `OrderService` via `enqueueCreditNote` | Refund of an invoiced order | `POST /api/v1/integrations/ecommerce/credit-notes` |
| `CREDIT_NOTE` (return) | `ReturnService` via `enqueueReturnCreditNote` | A return (RMA) is resolved | `POST /api/v1/integrations/ecommerce/credit-notes` |
| `OLD_GOLD_PURCHASE` | `ExchangeService` via `enqueueOldGoldPurchase` | An old gold exchange request is credited | `POST /api/v1/integrations/ecommerce/old-gold-purchases` |
| `ADVANCE` (installment) | `TreasurePlanService` via `enqueueAdvance` | A Treasure plan installment is paid | `POST /api/v1/integrations/ecommerce/advances` |
| `ADVANCE` (gift card sale) | `GiftCardService` via `enqueueGiftCardSale` | A gift card bought on the storefront is paid, or staff issue a card and record that it was paid for in cash, by UPI, by card or by bank transfer. Cards the shop gives away (`FREE`), staff-issued cards with no payment mode, and cards for old gold or for a return are not queued | `POST /api/v1/integrations/ecommerce/advances` |
| `ADVANCE_REFUND` | `TreasurePlanService` via `enqueueAdvanceRefund` | Staff close a Treasure plan and record an amount paid back | `POST /api/v1/integrations/ecommerce/advance-refunds` |

Files: [ErpSyncService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ErpSyncService.java),
[ErpSyncEvent.java](../../projects/store-api/src/main/java/com/jewelry/backend/entity/ErpSyncEvent.java),
[ErpSyncEventRepository.java](../../projects/store-api/src/main/java/com/jewelry/backend/repository/ErpSyncEventRepository.java),
[integrations.py](../../projects/erp-backend/app/api/v1/integrations.py).

Delivery and retries:

- A row starts `PENDING` with the JSON payload it will send. `ErpSyncService.flush()` runs every five minutes
  and delivers rows that are `PENDING` or `FAILED` with fewer than 30 attempts, oldest first.
- Each delivery is one HTTP POST to `ERP_BASE_URL` plus the path, with header `X-Api-Key`. Connect timeout is
  10 seconds and read timeout 30 seconds. The call is not inside a database transaction.
- A response whose JSON has `status: success` marks the row `SENT` and stores the ERP's reference
  (`invoice_id`, `voucher_no` or `purchase_invoice_no`). Anything else marks it `FAILED` with the error text.
- HTTP 409 means the ERP recomputed the GST and disagrees with the shop's totals. `flush()` skips such rows.
  They wait for a person: `POST /api/v1/orders/{id}/erp-sync` or `POST /api/v1/admin/exchange/{id}/erp-sync`
  (permission `erp.sync`), which ignore the attempt cap and the 409 hold.
- With `ERP_BASE_URL` or `ERP_API_KEY` blank nothing is sent and rows stay `PENDING`.

Idempotency:

- Store side: one row per (order, exchange request, installment, invoice, event type), enforced by a unique
  constraint, and every `enqueue*` method returns the existing row. Events that can repeat per order, or that
  have no order, are keyed on `reference` and looked up there first: the RMA number for a return's credit
  note (so one order can carry several), `GC-<card code>` for the sale of a gift card, and
  `TRS-<account id>-CLOSE` for the refund of a closed Treasure plan.
- ERP side: each handler looks for the shop's document number first and answers `already_recorded: true`
  instead of posting twice. Sales match on `invoice_no`; credit notes, advances and advance refunds on the
  journal `reference_no`; old gold purchases on `vendor_inv_no`. A replayed sale also posts a receipt, a
  set-off or a gift card write-off that was still missing.
- Sales are recorded under the shop's own invoice number through `external_invoice_no`; the bridge never
  allocates an ERP series number.

What the sale payload says about payment (`ErpSyncService.salePayload`), and what the ERP does with it:

| Block in the payload | Sent when | ERP posting |
|---|---|---|
| `payment` | Money was taken for this sale: through Razorpay, or at the counter (`mode` is `Cash`, `UPI`, `Card` or `Bank transfer`, with the order's `paymentReference`). The amount is the invoice total less every set-off below | A receipt: Dr the money account, Cr the customer |
| `exchange_credit` | The order used a gift card issued for old gold | A zero-sum set-off against the old-gold purchase credit on the customer |
| `advance_applied` | The order used a matured Treasure plan (reference `TRS-<account id>`) | A zero-sum set-off against the advance receipts on the customer |
| `gift_card_applied` | The order used a gift card that was paid for: bought on the storefront (with the card's buyer as `holder`), or issued by staff against a counter payment (the `holder` is the person the card was made out to). Also store credit issued for a return (no `holder`). Reference `GC-<card code>` | `_apply_gift_card`: when the holder is a different party, a journal first moves the credit from the holder to the buyer of the sale; then a zero-sum set-off settles the invoice |
| `gift_card_given` | The order used a gift card staff issued as given by the shop (`paymentMode` `FREE`); `amount` and reference `GC-<card code>` | `_write_off_gift_card`: a journal (Dr the expense ledger `DISC-001` "Gift Cards & Goodwill Given", Cr the customer) for the amount, capped at what is outstanding, and the invoice is marked settled by it. GST on the sale is unchanged. The ledger is created on first use |

- A gift card is never reported as a payment. A card staff issued with no payment mode (every such card
  issued before the Admin form asked how it was paid for) sends no block at all, so that part of the invoice
  stays open in the ERP for the accountant.
- The money account follows the mode (`is_cash_mode` and `_money_account_id` in `integrations.py`): mode
  `Cash` goes to the company's cash ledger (the first active account of type Cash by code); every other mode,
  and cash when no cash ledger exists, goes to the settlement account (`ECOMMERCE_SETTLEMENT_ACCOUNT_CODE`,
  else the default bank account). The same rule applies to receipts, advances, advance refunds and the refund
  payment of a credit note.
- A credit note carries `refund_paid` (what went back to the customer in money) and, for a counter sale,
  `refund_mode`. `ErpSyncService.putRefundMode` adds the mode (`Cash`, `UPI`, `Card` or `Bank transfer`, from
  the order's `paymentMethod`) to both credit-note payloads when the order has no Razorpay payment. A web
  order sends no mode, so its refund payment leaves the settlement account.
- An advance is Dr money account, Cr customer. An advance refund is the reverse: Dr customer, Cr bank or cash.

## 5. Background jobs

Store API. All use Spring `@Scheduled`; `@EnableScheduling` is on
[BackendApplication.java](../../projects/store-api/src/main/java/com/jewelry/backend/BackendApplication.java).
Cron times use the JVM time zone; both compose stacks set `TZ=Asia/Kolkata`.

| Method | Schedule | What it does |
|---|---|---|
| `AuthController.resetLoginAttempts` | every 60 s | Clears the in-memory login attempt counters |
| `ErpSyncService.flush` | every 5 min, first run after 60 s | Delivers outbox rows to the ERP |
| `MetalRateAutoLockJob.run` | every 5 min, first run after 2 min | After the configured hour (setting `metalRateAutoLockHour`, IST), locks today's rate board if none is locked and reprices metal-rate products. Skips an indicative (fallback) board |
| `SocialPublishJob.run` | every 5 min, first run after 3 min | Publishes approved Instagram and Facebook posts whose time has come, at most five per run |
| `InventoryAlertService.sendLowStockDigest` | daily 09:00 | E-mails the low-stock list to the admin address and the `companyEmail` setting |
| `AppointmentReminderJob.sendReminders` | daily 09:00 | Sends a reminder for each appointment requested for tomorrow, once per appointment |
| `TreasureReminderJob.sendReminders` | daily 09:30 | Sends a reminder for each active Treasure plan whose installment is due in three days |
| `LoyaltyService.expireDuePoints` | daily 02:30 | Expires loyalty point lots that are past their expiry date |

Store API start-up tasks:

| Class | When | What it does |
|---|---|---|
| [DataInitializer](../../projects/store-api/src/main/java/com/jewelry/backend/config/DataInitializer.java) | every start | Creates the admin user if missing, seeds the category tree (create-if-missing), calls `EmailTemplateSeeder.seed()` (creates missing e-mail templates, then corrects two listed sentences in stored templates that still hold them exactly) and `JournalSeeder.seed()` (inserts the six journal guides when `journal_articles` is empty) |
| [SchemaPatches](../../projects/store-api/src/main/java/com/jewelry/backend/config/SchemaPatches.java) | every start | Widens listed `varchar` columns to `TEXT` once |

ERP:

| Task | Schedule | What it does |
|---|---|---|
| `settings.validate_runtime()` in [main.py](../../projects/erp-backend/app/main.py) | start-up | Refuses to start with a missing database URL, a weak JWT secret or a wildcard CORS origin |
| `recurring_loop()` in [recurring.py](../../projects/erp-backend/app/api/v1/recurring.py) | 60 s after start, then every 6 hours | Posts recurring expense profiles that are due |
| `erp-migrate` container | each `docker compose up` | `alembic upgrade head` before the API starts |

The ERP sends no e-mail on a timer; every message is started by a user
([mail.py](../../projects/erp-backend/app/api/v1/mail.py)).

Host-level cron jobs (health alerts and nightly database dumps) are described in
[deploy/README.md](../../deploy/README.md).

## 6. Configuration

Variable names only. Values live in env files on the hosts and are never committed.

| App | Reads settings from | Variables |
|---|---|---|
| Store API | [application.yml](../../projects/store-api/src/main/resources/application.yml), filled from `.env.backend` (example: [.env.backend.example](../../.env.backend.example)) | Database: `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_JPA_HIBERNATE_DDL_AUTO`. Auth: `JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `AUTOMATION_API_KEY`. Web: `CORS_ALLOWED_ORIGINS`, `FRONTEND_URL`, `API_URL`. Mail: `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`. Payments: `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `RAZORPAY_ALLOW_TEST_MODE` (local runs only). Bridge: `ERP_BASE_URL`, `ERP_API_KEY`. Messaging: `WHATSAPP_PROVIDER`, `WHATSAPP_PHONE_NUMBER_ID`, `WHATSAPP_ACCESS_TOKEN`, `WHATSAPP_DEFAULT_LANGUAGE`, `SMS_PROVIDER`, `SMS_API_KEY`, `SMS_SENDER_ID`, `SMS_ENDPOINT`, `SMS_TEMPLATE_ID`. Social: `META_SOCIAL_ACCESS_TOKEN`, `META_INSTAGRAM_USER_ID`, `META_FACEBOOK_PAGE_ID`. Rates: `GOLDAPI_KEY`, `METAL_RATES_GOLD_API_URL`, `METAL_RATES_FX_URL`, `METAL_RATES_FX_FALLBACK_URL`, `METAL_RATES_CACHE_MINUTES`. Storage: `R2_ACCESS_KEY`, `R2_SECRET_KEY`, `R2_ENDPOINT`, `R2_BUCKET_NAME`, `R2_PUBLIC_URL`. Cart: `CART_SHIPPING_THRESHOLD`, `CART_STANDARD_SHIPPING_FEE`, `CART_GIFT_WRAP_FEE` |
| Store PostgreSQL | `.env.backend` | `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` |
| Store API, business settings | The `GlobalSetting` table, edited on the admin Settings and Metal rates pages (`GET`/`PUT /api/v1/admin/settings`) | Keys read in code include `companyLegalName`, `companyGstin`, `companyPan`, `companyStateCode`, `companyAddress`, `companyPhone`, `companyEmail`, `invoiceSeriesPrefix`, `taxRateJewelry`, `taxRateGemstones`, `taxRateDefault`, `usdRate`, `eurRate`, `gbpRate`, `metalRateProvider`, `metalRateDutyPct`, `metalRatePremiumPct`, `metalRateAutoLockHour`, `appointmentSlotMinutes`, `returnWindowDays`, `loyaltyMaxRedeemPct`, `socialAutoPublish`, `home.*`, `repairPrice*`, `wa.template.<event>`, `sms.template.<event>` |
| Admin SPA | [environment.prod.ts](../../projects/admin/src/environments/environment.prod.ts) placeholders, replaced by [docker/admin-env-subst.sh](../../docker/admin-env-subst.sh) from the container environment (`.env.backend` on the core host) | `API_URL` (required), `STOREFRONT_URL` |
| Storefront | [environment.prod.ts](../../projects/storefront/src/environments/environment.prod.ts) placeholders, replaced by [docker/env-subst.sh](../../docker/env-subst.sh) from `.env.frontend` (example: [.env.frontend.example](../../.env.frontend.example)) | `API_URL`, `SSR_API_URL`, `NG_ALLOWED_HOSTS`, `RAZORPAY_KEY`, `WHATSAPP_NUMBER`, `COMPANY_ADDRESS`, `COMPANY_PHONE`, `COMPANY_EMAIL`, `COMPANY_INSTAGRAM`, `COMPANY_FACEBOOK`, `PORT`, `HOST`, `NODE_ENV` |
| Storefront, runtime content | `GET /api/v1/settings` (public subset of `GlobalSetting`) through [setting.service.ts](../../projects/storefront/src/app/services/setting.service.ts) | Contact details, currency rates, `home.*` content, `repairPrice*` |
| ERP API | [config.py](../../projects/erp-backend/app/core/config.py) (`pydantic-settings`), filled from `.env.erp` (example: [.env.erp.example](../../.env.erp.example)) and the compose file | `DATABASE_URL`, `SYNC_DATABASE_URL`, `JWT_SECRET`, `JWT_ALGORITHM`, `JWT_EXPIRE_MINUTES`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `COMPANY_STATE_CODE`, `COMPANY_STATE_NAME`, `GST_RATE_MATERIAL`, `GST_RATE_MAKING`, `GST_RATE_RCM`, `ECOMMERCE_API_KEY`, `ECOMMERCE_SETTLEMENT_ACCOUNT_CODE`, `ECOMMERCE_COMPANY_ID`, `ECOMMERCE_OLD_GOLD_MATERIAL_CODE`, `ECOMMERCE_OLD_SILVER_MATERIAL_CODE`, `EINVOICE_PROVIDER`, `EINVOICE_BASE_URL`, `EINVOICE_CLIENT_ID`, `EINVOICE_CLIENT_SECRET`, `EINVOICE_USERNAME`, `EINVOICE_PASSWORD`, `EINVOICE_GSTIN`, `EINVOICE_THRESHOLD_INR`, `TDS_194Q_ENABLED`, `TDS_194Q_THRESHOLD_INR`, `TDS_194Q_RATE`, `TDS_NO_PAN_RATE`, `TCS_206C1H_ENABLED`, `TCS_206C1H_THRESHOLD_INR`, `TCS_206C1H_RATE`, `CORS_ORIGINS`, `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM`, `SMTP_FROM_NAME`, `ENVIRONMENT`. Read directly from the environment in `parties.py`: `GSTIN_API_KEY`, `SUREPASS_TOKEN` |
| ERP API, company data | The `companies` table, edited on the ERP Settings page (`GET`/`PATCH /api/v1/company`); the non-secret view of the deployment is `GET /api/v1/settings/runtime` | Company identity, bank and cash accounts |
| ERP migrations | [migrations/env.py](../../projects/erp-backend/migrations/env.py) | `ALEMBIC_DATABASE_URL`, else `SYNC_DATABASE_URL`, else `DATABASE_URL` |
| ERP UI | No runtime environment. API URLs are relative. The rewrite target is read in `next.config.js` | `INTERNAL_BACKEND_URL` |
| Core compose stack | `deploy/core/.env` (example: [deploy/core/env.example](../../deploy/core/env.example)) | `API_HOST`, `ADMIN_HOST`, `ACME_EMAIL`, `POSTGRES_VOLUME`, `BACKEND_IMAGE`, `ADMIN_IMAGE` |
| Edge compose stack | `deploy/edge/.env` (example: [deploy/edge/env.example](../../deploy/edge/env.example)) | `STORE_HOSTS`, `ERP_HOST`, `ACME_EMAIL`, `ERP_POSTGRES_PASSWORD`, `ERP_POSTGRES_PASSWORD_URLENC`, `ERP_POSTGRES_VOLUME`, `FRONTEND_IMAGE`, `ERP_BACKEND_IMAGE`, `ERP_FRONTEND_IMAGE` |

The store API has no default for the database, `JWT_SECRET`, admin credentials, mail host and the R2
variables; a missing one stops start-up. `DEPLOYMENT_GUIDE.md` section 2 explains which may be left empty.

## 7. Build and release

| Workflow | Trigger | What it does |
|---|---|---|
| [pr-checks.yml](../../.github/workflows/pr-checks.yml) | Pull request to `main`, manual | `erp-backend-tests`: `pytest` without the integration file. `tsc (storefront)`, `tsc (admin)`, `tsc (erp-frontend)`: type checks. `backend-image`: builds the store API image without pushing, which runs the Java tests. `image (storefront)`, `image (admin)`: builds both web images without pushing |
| [docker-build-push.yml](../../.github/workflows/docker-build-push.yml) | Push to `main`, manual | Builds five images and pushes each to GHCR tagged `latest` and the commit SHA |
| [deploy.yml](../../.github/workflows/deploy.yml) | After a successful image build on `main`, manual | For `core` then `edge`: installs the SSH key, optionally writes the automation and Meta settings into the core host's `.env.backend`, then runs [deploy/deploy.sh](../../deploy/deploy.sh). A host without its key secret is skipped |

Images (name suffix after the lower-cased repository name):

| Suffix | Dockerfile | Contents |
|---|---|---|
| `-backend` | [projects/store-api/Dockerfile](../../projects/store-api/Dockerfile) | `gradle test bootJar`, then a JRE 21 image with ffmpeg and ImageMagick |
| `-frontend` | [docker/frontend.Dockerfile](../../docker/frontend.Dockerfile) | `npm run build:prod` and `build:validate`, then Node running `dist/server/server.mjs` after `env-subst.sh` |
| `-admin` | [docker/admin.Dockerfile](../../docker/admin.Dockerfile) | `ng build admin`, then nginx with `admin-env-subst.sh` as an entrypoint script |
| `-erp-backend` | [projects/erp-backend/Dockerfile](../../projects/erp-backend/Dockerfile) | Python 3.12 with the wheels from `requirements.txt`; also used by `erp-migrate` |
| `-erp-frontend` | [projects/erp-frontend/Dockerfile](../../projects/erp-frontend/Dockerfile) | Next.js standalone build on Node 20 |

How a merge reaches the servers:

1. A pull request must pass `pr-checks.yml`.
2. The merge to `main` starts `docker-build-push.yml`. A failing Java test fails the `backend` image build.
3. When that workflow succeeds, `deploy.yml` checks out the commit whose images were built and runs
   `deploy.sh core` and then `deploy.sh edge`.
4. `deploy.sh` copies the compose file, Caddyfile and helper scripts to the host, refuses to continue if the
   host's Caddyfile or compose file was edited by hand, then runs `docker compose pull` and `up -d`.
5. On the edge host `erp-migrate` applies new Alembic revisions before the ERP API restarts. On the core host
   Hibernate updates the store schema when the API starts.

The step-by-step commands are in [DEPLOYMENT_GUIDE.md](../../DEPLOYMENT_GUIDE.md) and
[deploy/README.md](../../deploy/README.md). A full local run of both stacks is described in
[docs/E2E_RUN.md](../E2E_RUN.md).

## Known gaps

- The store database has no migration tool. Schema changes rely on Hibernate `ddl-auto=update` and
  `SchemaPatches` (see [store-api.md](store-api.md)).
- `POST /api/v1/admin/backup` only writes an audit log row, and nothing in the admin calls it any more: the
  backup buttons were removed. Database dumps are taken by the host cron job in
  [deploy/backup.sh](../../deploy/backup.sh). The admin's System Maintenance page says so, but cannot show
  whether last night's job succeeded.
- The ERP declares `R2_*` settings in `config.py`, but no other ERP module reads them. Bill scans are kept in
  the ERP database, not in object storage (see [erp.md](erp.md)).
- Bridge events that have no order or exchange request (Treasure installments, gift card sales, Treasure
  closure refunds) have no manual resend endpoint. After 30 failed attempts they stay `FAILED` until the row
  is changed in the database.
- The refund of a counter sale is a record only: the store API marks the amount as refunded and the ERP
  posts the payment out of the cash or settlement ledger, but staff hand the money back over the counter.
- The Treasure closure refund is a record only: the store API does not move the money.
- A gift card that was spent, restored by a cancelled order and then spent by a different customer: the ERP
  moves the credit from the card's buyer a second time, although the cancellation left it on the first
  customer. That case needs a manual transfer between the parties in the ERP.
- A gift card that staff issued with no payment mode still sends no block with the sale it pays, so that
  part of the invoice stays open in the ERP. The Admin form now always asks; the cards issued before it did
  are the ones affected.
- The storefront's journal pages need the store API at render time. With the API unreachable an article
  page answers 503 and the list page shows that the guides could not be loaded.
- Emptying `journal_articles` brings the six seeded guides back at the next start of the store API.
- A counter sale with a `storeId` reduces that shop's `product_stocks` count; without one it reduces
  `Product.stock` (the warehouse quantity).
- A bill scan no purchase bill points at is deleted by a later upload once it is 24 hours old. A bill form
  left open longer than that can be saved pointing at a scan that is already gone (see [erp.md](erp.md)).
- The memory caps in the "Memory budget" table of `deploy/README.md` differ from the `mem_limit` values in the
  two compose files. The compose files are what runs.
