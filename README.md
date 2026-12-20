# Caratloop e-commerce

Five deployables live in this repository:

| Path | What it is | Stack |
|---|---|---|
| `projects/storefront/` | Public storefront (SSR) | Angular 20 standalone components, Tailwind CSS v4, Express SSR |
| `projects/admin/` | Back-office admin app | Angular 20, Tailwind CSS v4 |
| `projects/store-api/` | REST API | Spring Boot, PostgreSQL, Razorpay, Cloudflare R2 |
| `projects/erp-backend/` | ERP API: double-entry ledger, GST, inventory costing, job work | FastAPI, SQLAlchemy, Alembic, PostgreSQL |
| `projects/erp-frontend/` | ERP web UI | Next.js 14, React 18, Tailwind CSS v3 |

## Storefront

```bash
npm install
npm start                 # http://localhost:4200, expects the API at http://localhost:8080/api/v1
npm run build:prod        # production browser + server bundles in dist/storefront
npm run build:prod:ssr    # same, then validates the SSR output (scripts/validate-build.js)
npm run serve:ssr:storefront   # run the built SSR server
```

Runtime configuration for the storefront comes from `projects/storefront/src/environments/` at build time and from
`docker/env-subst.sh` inside the Docker image. On the edge VM the values come from `.env.frontend` (see `.env.frontend.example`); a laptop run uses `.env.local.example`.

### Design system

The storefront follows the Apple-style system documented in `DESIGN.md` with the brand's champagne gold
as the single action colour. Tokens live in `projects/storefront/tailwind.config.js`; shared component classes
(`btn-apple-pill`, `input-field`, `store-utility-card`, ...) live in `projects/storefront/src/styles.css`. Pages are standalone
components with inline templates under `projects/storefront/src/app/pages`, shared UI under `projects/storefront/src/app/components`. The fixed
two-tier header is 96px tall and `app.ts` pads `<main>` for it, so pages must not add their own top offset.

## Admin

```bash
npx ng serve admin        # http://localhost:4300 by default in docker-compose.local.yml
npx ng build admin --configuration production
```

The admin has its own `projects/admin/tailwind.config.js`.

## Backend

See `projects/store-api/` (Gradle). Required environment variables are listed in `.env.backend.example`; the
service refuses to start without `JWT_SECRET` and admin credentials. Without Razorpay keys it starts, and the
payment endpoints answer 503 until the keys are set.

## ERP

The ERP is a separate service with its own PostgreSQL database and its own login. The store API posts every
invoiced web order and every refund to it through `POST /api/v1/integrations/ecommerce/*` (see
`DEPLOYMENT_GUIDE.md` section 3b). `docs/BUSINESS_GAPS.md` records what the business still needs from the software.

```bash
cd projects/erp-backend && pip install -r requirements.txt pglast && python -m pytest -q   # about 1,400 tests, no database needed
cd projects/erp-frontend && npm install && npm run dev                              # http://localhost:3000
docker compose -f docker-compose.erp.yml --env-file .env.erp up -d                  # GHCR images; add --build to build from source
```

The schema is owned by Alembic (`projects/erp-backend/migrations`); run `alembic upgrade head` against a
fresh database rather than any SQL dump. Both ERP folders were imported with `git subtree` and keep their
history; `git log -- projects/erp-backend` shows it.

## Deployment

`deploy/README.md` describes the two production VMs and `DEPLOYMENT_GUIDE.md` the configuration. Docker definitions:
`docker/frontend.Dockerfile`, `docker/admin.Dockerfile`, `projects/store-api/Dockerfile`, `projects/erp-*/Dockerfile`, the
per-VM stacks in `deploy/core` and `deploy/edge`, and `docker-compose.local.yml` / `docker-compose.erp.yml` for laptops. GitHub Actions
(`.github/workflows/docker-build-push.yml`) builds and pushes all five images (backend, storefront, admin,
ERP backend, ERP frontend) on every push to `main`.

This repository is public: never commit `.env*` files with real values.

## Documentation

`docs/README.md` is the index: business overview and modules, technical guides for each app, and the design of
both databases (generated from the code by `scripts/docs/`).

## Automation and plans

`docs/AUTOMATION.md` describes the scheduled cloud sessions (engineering, marketing, conversion and ops teams) that
open PRs against this repository, and the rules they follow. `docs/BACKEND_CONSOLIDATION.md` proposes moving the
store API onto the ERP's FastAPI service and one database.
