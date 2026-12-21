# Working in this repository

Read `README.md` first for the layout. This file records the conventions an agent or contributor must keep.

## Storefront (`projects/storefront/`)

- Angular 20, standalone components, inline `template:` strings, signals for state, `ChangeDetectionStrategy.OnPush`
  on presentational components. Routes are lazy `loadComponent` entries in `projects/storefront/src/app/app.routes.ts`.
- Tailwind CSS **v4**. `projects/storefront/src/styles.css` imports Tailwind, loads `projects/storefront/tailwind.config.js` via `@config`, and defines the
  shared classes. There is no `@tailwind base/components/utilities` and no PostCSS `tailwindcss` plugin; the
  `.postcssrc.json` uses `@tailwindcss/postcss`.
- Design language: `DESIGN.md` (Apple-style canvases, ink text, hairlines, pill buttons) with `#D4AF37` gold as the
  only action colour. Reuse `btn-apple-pill`, `btn-apple-pill-secondary`, `btn-outline`, `input-field`,
  `store-utility-card`, `badge`, `active-press` before writing new button or card markup. No gradients as
  backgrounds and no shadows on cards, buttons or text; `product-surface-shadow` is the one product shadow.
- Layout: `app.ts` renders the only `<main>` and pads it `pt-[96px]` for the fixed header. Pages use `<div>` /
  `<section>` roots and never add their own header offset.
- Colours: use the hex tokens already in use (`#1d1d1f` ink, `#6e6e73`/`#7a7a7a` muted, `#e0e0e0` hairline,
  `#f5f5f7` parchment, `#fafafc` pearl, `#1c1c1e` dark tile). Legacy `gold-*` / `diamond-*` scales still resolve
  (they map onto the same ramp) but new code should use the hex tokens or the named tokens in `projects/storefront/tailwind.config.js`.
- API base URL comes from `environment.apiUrl`; HTTP calls go through the services in `projects/storefront/src/app/services` and the
  interceptors in `projects/storefront/src/app/interceptors`. Do not read `window`/`document` without a platform check: the app is SSR.
- The repository is public. Never commit secrets; `.env*` files are ignored for that reason.

## ERP (`projects/erp-backend`, `projects/erp-frontend`)

- Backend: FastAPI, async SQLAlchemy with raw SQL under the `caratloop` schema, Decimal for every money value,
  Alembic owns the schema. A new column or CHECK vocabulary is a new migration under `migrations/versions`
  plus its SQL twin under `migrations/sql`; never edit an applied migration.
- Ledger postings must balance; `tests/test_ledger_invariant.py` and `tests/test_check_constraint_vocabularies.py`
  guard this. Run `python -m pytest -q` in `projects/erp-backend` (no database needed except
  `test_migrations_integration.py`).
- The storefront bridge (`app/api/v1/integrations.py`) records web invoices under the shop's own number via
  `CreateSalesInvoiceRequest.external_invoice_no`; keep that path idempotent and never let it allocate a `CL/` number.
- Frontend: Next.js app router, relative API URLs only (no `NEXT_PUBLIC_API_URL`), company data from `/auth/me`.
  Printed documents use the invoice's stored lines; never derive lines client-side.

## Checks before finishing

```bash
npx tsc --noEmit -p projects/storefront/tsconfig.app.json  # storefront types
npx ng build storefront --configuration production
npx ng build admin --configuration production               # when the admin changed
(cd projects/erp-backend && python -m pytest -q)            # when the ERP backend changed
```

The storefront build prints one Beasties warning ("1 rules skipped due to selector errors"); it is a critical-CSS
inlining notice, not a build failure.

## Documentation

`docs/README.md` indexes the business, technical and database documents. When a change adds or removes a route,
endpoint, permission, setting or feature, update the matching table under `docs/technical` or `docs/business` in the
same pull request. The database documents are generated: after changing a JPA entity run
`python scripts/docs/store_db.py`, after adding an ERP migration run `python scripts/docs/erp_db.py`, and commit the
result. Customer-facing text never says a stone is certified unless that product carries a certificate; the house
line is "We can arrange any lab certification you need." The same holds for e-mail templates and journal guides.
Guides are general, conservative gemmology: no prices, no claims about this shop's stock, and astrological use
described as tradition, never as a result.

## Git hygiene

This working tree often carries unrelated in-progress changes (backend Gradle files, compose files). Stage files
explicitly by path rather than `git add -A`.
