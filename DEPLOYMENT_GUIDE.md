# Caratloop Deployment & Workflow Guide

Five images are built by `.github/workflows/docker-build-push.yml` on every push to `main` and pushed to GHCR:
`gemera_ecomm-backend` (Spring Boot API), `gemera_ecomm-frontend` (Angular SSR storefront), `gemera_ecomm-admin`
(Angular admin behind nginx), `gemera_ecomm-erp-backend` (FastAPI ERP API) and `gemera_ecomm-erp-frontend` (Next.js
ERP UI). The image names follow the GitHub repository name; override them with `BACKEND_IMAGE`, `FRONTEND_IMAGE`,
`ADMIN_IMAGE`, `ERP_BACKEND_IMAGE`, `ERP_FRONTEND_IMAGE` if the repository is renamed. All five packages are public, so
the VMs pull them without logging into GHCR.

## 1. Topology

**Oracle free-tier VMs (current production):** `deploy/README.md` describes the two-VM layout actually in use, with
one compose stack per VM under `deploy/core` (store API, PostgreSQL, admin, Caddy) and `deploy/edge` (storefront, ERP,
Caddy), memory caps for the 500 MB boxes, automatic HTTPS and the `deploy/deploy.sh` push script. Two compose files
stay in the repository root for running outside production:

| Host | Compose file | Runs | Public ports |
|---|---|---|---|
| Core VM | `deploy/core/docker-compose.yml` | PostgreSQL, API, admin SPA, Caddy | 80, 443 |
| Edge VM | `deploy/edge/docker-compose.yml` | SSR storefront, ERP PostgreSQL, ERP API, ERP UI, Caddy | 80, 443 |
| Any host | `docker-compose.erp.yml` | ERP PostgreSQL, ERP API, ERP UI on its own | none (loopback 3001 UI, 8010 API; proxy the UI) |
| Laptop | `docker-compose.local.yml` | everything from source | 5432 (localhost only), 8080, 4200, 4300 |

The storefront and admin images are built from `docker/frontend.Dockerfile` and `docker/admin.Dockerfile` (build
context: the repository root); their start-up scripts and the admin nginx config live in the same folder.

PostgreSQL is not published on the Core VM; connect through an SSH tunnel:

```bash
ssh -N -L 5432:localhost:5432 user@core-vm
```

Put a TLS-terminating reverse proxy (nginx, Caddy or the cloud load balancer) in front of the API and the admin, and
list the resulting HTTPS origins in `CORS_ALLOWED_ORIGINS`. With the `prod` Spring profile active, non-HTTPS origins are
rejected.

## 2. Configuration

Each compose file reads the env files below; `deploy/bootstrap.sh` creates them on the VMs from the examples:

| Compose file | Env file | Example |
|---|---|---|
| `deploy/core/docker-compose.yml` | `.env.backend` | `.env.backend.example` |
| `deploy/edge/docker-compose.yml` | `.env.frontend`, `.env.erp` | `.env.frontend.example`, `.env.erp.example` |
| `docker-compose.local.yml` | `.env.local` | `.env.local.example` |
| `docker-compose.erp.yml` | `.env.erp` | `.env.erp.example` |

The examples document every variable. The API has no defaults for the database, `JWT_SECRET`, admin credentials, SMTP
and the R2 bucket, and refuses to start if one is missing. `GOLDAPI_KEY` may be left empty (see Metal rates below). `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` may be
left empty: online card payment and gift-card purchase then answer 503 until keys are provided. The storefront's
`RAZORPAY_KEY` must equal `RAZORPAY_KEY_ID`.

**Razorpay webhook.** On the Razorpay dashboard add a webhook with URL `https://<api-host>/api/v1/payments/webhook`
subscribed to the events `payment.captured`, `order.paid` and `payment.failed`, and put the secret you choose there into
`RAZORPAY_WEBHOOK_SECRET`. The endpoint needs no JWT; it verifies the `X-Razorpay-Signature` header against that secret
and answers 401 when the secret is unset or the signature does not match. A captured payment marks the matching order
PAID (or activates the matching gift card) and sends the confirmation e-mail, so an order completes even when the
customer closes the browser before the checkout page can confirm it. Retries are safe: an already-PAID order is left alone.

Set `NG_ALLOWED_HOSTS` in `.env.frontend` to the public host names (for example `www.caratloop.com,caratloop.com`):
Angular SSR refuses to server-render a request whose Host header is not listed and silently falls back to
client-side rendering, which costs SEO. `localhost` is always allowed for the health probe.

Frontend bundles are built once with placeholder tokens; `env-subst.sh` (storefront) and `admin-env-subst.sh` (admin)
replace them from the environment when the container starts, so one image serves every environment. The admin container
exits immediately if `API_URL` is missing.

Schema management is Hibernate `ddl-auto=update` (there is no migration tool). Do not switch to the `prod` profile's
`validate` mode on an empty database.

## 3. First deployment

Follow `deploy/README.md`: `deploy/deploy.sh core ... --bootstrap` and `deploy/deploy.sh edge ... --bootstrap` prepare
each VM and create the env files, then the same command without `--bootstrap` starts the stack.

Then sign in to the admin (`https://admin.<domain>`) with `ADMIN_EMAIL` / `ADMIN_PASSWORD` and fill in Settings: company contact details
(shown in the storefront footer), tax rates, currency rates, and the Home page card (hero copy, hero image, trust badges,
configurator base price). Add stores under Stores and mark products "Show on home page" to feature them.

## 3a. ERP

```bash
cp .env.erp.example .env.erp   # edit; POSTGRES_PASSWORD_URLENC is the URL-encoded password
docker compose -f docker-compose.erp.yml --env-file .env.erp pull
docker compose -f docker-compose.erp.yml --env-file .env.erp up -d
curl -fsS http://127.0.0.1:8010/health
```

Add `--build` to `up` to build the two ERP images from `projects/` instead of pulling them.

`erp-migrate` runs `alembic upgrade head` and the API waits for it. The ERP UI (127.0.0.1:`ERP_UI_PORT`, default 3001) proxies `/api/v1` to the API itself, so the only public route is the UI: add an ERP host name to the same TLS reverse proxy that fronts the admin and API and point it at that port. The API port 8010 stays loopback-only; the storefront bridge reaches it there.

## 3a-ii. Checking the books

The ERP's Accounting page has a Reconcile tab backed by `GET /api/v1/reports/reconciliation`: seventeen checks
(trial balance, balance sheet, P&L vs balance sheet, GST, ITC and RCM registers vs accounts, stock vs stock
accounts, every invoice and bill journalled, credit notes applied, outstanding vs ledgers, opening journals).
Run it after every month's postings; a red row names the vouchers involved. If a database was fed by the
storefront bridge before 2026-10-02, run `projects/erp-backend/scripts/correct_unapplied_credit_notes_and_stock_rounding.sql`
once (it applies bridge credit notes to their invoices and rounds purchase lines to the paisa; idempotent, audited).

## 3b. Storefront to ERP bridge

Every paid web order (or dispatched cash-on-delivery order) is invoiced by the store API in its own
`WEB/{FY}/{n}` series and posted to the ERP as a sales invoice under that same number; refunds post a
credit note and the refund payment. Configuration:

| Where | Variable | Value |
|---|---|---|
| `.env.backend` | `ERP_BASE_URL` | The ERP's public address on the Edge VM, `https://<ERP_HOST>` (use `http://127.0.0.1:8010` only when both run on one host) |
| `.env.backend` | `ERP_API_KEY` | A long random secret |
| `.env.erp` | `ECOMMERCE_API_KEY` | The same secret |
| `.env.erp` | `ECOMMERCE_SETTLEMENT_ACCOUNT_CODE` | Ledger code of the bank account Razorpay settles into (default `BNK-001`) |
| `.env.erp` | `ECOMMERCE_COMPANY_ID` | Only when the ERP holds more than one company |
| `.env.erp` | `ECOMMERCE_OLD_GOLD_MATERIAL_CODE`, `ECOMMERCE_OLD_SILVER_MATERIAL_CODE` | Item-master codes old metal bought through the storefront exchange programme is booked into (defaults `OLD-GOLD`, `OLD-SILVER`; created on first use, set their stock account in the ERP item master) |

Both sides may be left empty: orders then queue in the store API (`erp_sync_events`, status PENDING)
and are posted once the bridge is configured, from the admin order page ("Sync to ERP now") or by the
five-minute retry job. A 409 from the ERP means the two systems disagree on GST for that order; fix the
rate settings (admin Settings, tax rates; ERP item master or `GST_RATE_*`) and retry from the admin.
The ERP records these postings under a service user `ecommerce-bridge@caratloop.local` that cannot sign in.

Repair service invoices (SRV series) and Treasure installments (as on-account advances) post through the same bridge.

Old gold exchange: when the admin credits an exchange request, the store API posts an RCM purchase from the
customer to `POST /api/v1/integrations/ecommerce/old-gold-purchases`; the customer's credit is a store gift card, and
the web sale that redeems it carries an `exchange_credit` block so the ERP sets the purchase off against the sale.

Messaging: `WHATSAPP_PROVIDER=meta` with `WHATSAPP_PHONE_NUMBER_ID` and `WHATSAPP_ACCESS_TOKEN` (templates named
`caratloop_<event>` must be approved in the WhatsApp Business account; override names per event in admin Settings,
Messaging), and `SMS_PROVIDER=msg91|http` with `SMS_API_KEY`, `SMS_SENDER_ID`, `SMS_ENDPOINT`, `SMS_TEMPLATE_ID`. Both
default to disabled; e-mail always sends. Test either channel from the admin Notifications page.

ERP e-invoicing: `EINVOICE_PROVIDER=nic` with the GSP base URL and credentials in `.env.erp` (see
`projects/erp-backend/app/core/config.py`); use `fake` to exercise the flow without a GSP. TDS and TCS are off until
`TDS_194Q_ENABLED` / `TCS_206C1H_ENABLED` are set.

Metal rates: no key is needed. Spot prices come from gold-api.com and USD/INR from frankfurter.dev (er-api as a
fallback); `GOLDAPI_KEY` is only needed if the admin switches the provider to GOLDAPI_IO. Customs duty, local premium
and the auto-lock hour are set on the admin Metal rates page, where the rate of the day is locked and products priced
from the rate are repriced.

Seller details printed on web invoices come from admin Settings (legal name, GSTIN, PAN, address,
state code, invoice series prefix).

## 4. Updating

```bash
deploy/deploy.sh core opc@<core-vm> ~/.ssh/core.key     # pulls the new images and restarts the core stack
deploy/deploy.sh edge opc@<edge-vm> ~/.ssh/edge.key     # same for the edge stack
docker compose -f docker-compose.erp.yml --env-file .env.erp pull && docker compose -f docker-compose.erp.yml --env-file .env.erp up -d
```

## 5. Local development

Without Docker: `npm start` (storefront on 4200), `npx ng serve admin` (admin), and the API from `projects/store-api/` with Gradle
(`./gradlew bootRun`) pointing at a local PostgreSQL through the same environment variables.

With Docker: `cp .env.local.example .env.local`, then `docker compose -f docker-compose.local.yml up --build`.
