# Consolidating the two backends

Status: **proposal**, written 2026-12-19. Nothing here is implemented yet; each phase below lands as its own PRs.

## Where we are

| | Store API (`projects/store-api/`) | ERP API (`projects/erp-backend/`) |
|---|---|---|
| Stack | Spring Boot (Java), JPA/Hibernate | FastAPI, async SQLAlchemy, raw SQL |
| Size | ~31.7k lines, 41 controllers, ~240 endpoints, 8 scheduled jobs | ~26.8k lines, ~187 endpoints |
| Schema | Hibernate `ddl-auto=update`, no migrations | Alembic migrations + SQL twins |
| Database | PostgreSQL 15 on the core VM | PostgreSQL 16 on the edge VM |
| Tests | ~29 Java test classes (370+ tests), run in the image build | 900+ offline pytest tests |
| Runtime memory | JVM capped at 520 MB on a ~500 MB VM (swap carries the rest) | one uvicorn worker, 160 MB |

The two talk over HTTPS: the store API keeps an outbox and posts every invoiced web order, refund, RCM purchase and
Treasure advance to `POST /api/v1/integrations/ecommerce/*` on the ERP, authenticated by a shared key.

What this costs:

1. **Two languages, two ORMs, two test stacks.** Every automated change and every new developer has to work in both.
2. **Memory.** The JVM is the largest process on the free-tier VMs and caused the OOM freeze of 2026-10-31.
3. **Two databases and a network hop** for something that is one business: stock and money are recorded twice and
   reconciled through the outbox, so a failed sync shows up as a difference between the admin and the books.
4. **Schema drift risk** on the store side, where Hibernate alters tables at start-up with no reviewed migration.

## Target

One Python service (FastAPI) and one PostgreSQL with two schemas:

- `caratloop` (the ERP schema, unchanged) for books, tax, stock valuation and job work;
- `store` for catalogue, customers, carts, orders, payments, loyalty, appointments and the rest of the web shop,
  owned by Alembic like the ERP.

The storefront, admin and ERP UI keep their URLs: Caddy routes `/api/v1/*` on `api.` to the same process.
The outbox stays as an **in-process** domain event (order invoiced, refund paid) posted in the same transaction, so the
books can no longer disagree with the shop.

Why Python and not Java: the ERP holds the harder domain (double-entry ledger, GST returns, e-invoice, costing) and the
larger test suite; it already runs in 160 MB; and both automation and the Next.js ERP UI already assume it.

## Phases

Each phase ships behind the existing API contract, so the storefront and admin do not change until phase 4.

1. **Freeze the store schema.** Generate an Alembic baseline from the live store database (`pg_dump --schema-only`),
   switch Hibernate to `ddl-auto=validate`, and make every store schema change a reviewed migration from then on.
   Low risk; removes drift today.
2. **One database.** Move the ERP schema onto the core PostgreSQL (or both onto a managed PostgreSQL, see below) as
   separate schemas with separate roles. The bridge keeps working over loopback.
3. **Port the store API module by module** into `projects/erp-backend/app/store/`, in this order, each behind a
   Caddy path route so traffic moves one module at a time and can move back:
   metal rates and pricing → catalogue and search → customers and auth → cart, checkout and Razorpay → orders,
   invoices, returns → loyalty, Treasure, gift cards → appointments, repairs, RFQ, exchange → notifications →
   analytics and admin. The Java tests for each module are rewritten as pytest contract tests first, run against the
   Java service to prove they describe it, and then against the Python port.
4. **Retire the JVM.** Remove `projects/store-api/`, its image and its CI job; reclaim ~520 MB on the core VM.

Estimate: phase 1 about a week, phase 2 a few days, phase 3 is the bulk (roughly one module a week, with the
checkout/payments module done last of the risky ones and with a real Razorpay test), phase 4 a day.

## Decisions needed from the owner

- **Go / no-go on phase 3.** Phases 1 and 2 are worth doing on their own even if the port never happens.
- **Managed database or VMs.** Moving PostgreSQL to a managed service (with automated backups and point-in-time
  recovery) removes the largest operational risk of the free-tier VMs; it costs money each month.
- **Cut-over window** for the checkout module (a low-traffic night, with Razorpay webhooks pointed at the new path).
