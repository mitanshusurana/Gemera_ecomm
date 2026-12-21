# Caratloop documentation

Start here. Each document says who it is for.

**[What is pending](PENDING.md)** is the one list of everything not done: the owner's tasks, what to check after the last release, what the software does not do yet, proposals waiting for a decision, and what each open item needs before work on it can start.

## Business

| Document | Read it to learn |
|---|---|
| [Business overview](business/overview.md) | What Caratloop sells, who uses the software, and how each business flow runs from start to finish |
| [Modules](business/modules.md) | Every feature, where customers and staff find it, and what the owner must set up before it works |
| [Business gaps](BUSINESS_GAPS.md) | What the business still needs from the software |
| [ERP compared with Zoho Books](ZOHO_PARITY.md) | Which accounting features the ERP has, feature by feature |

## Technical

| Document | Read it to learn |
|---|---|
| [Architecture](technical/architecture.md) | The five apps, the two servers, how they talk, sign-in, background jobs and releases |
| [Storefront](technical/storefront.md) | The customer site: routes, services, server-side rendering, design system |
| [Admin](technical/admin.md) | The back office: routes, permissions, the product form |
| [Store API](technical/store-api.md) | Every endpoint and who may call it, pricing, feeds, errors, tests |
| [ERP](technical/erp.md) | The accounting API and its web UI: routers, ledger rules, migrations |
| [Deployment guide](../DEPLOYMENT_GUIDE.md) and [deploy folder](../deploy/README.md) | How a merge reaches the servers and how to set a server up |
| [Automated teams](AUTOMATION.md) | The scheduled agents that work on the store and what they may do |
| [Local end-to-end run](E2E_RUN.md) | Running both stacks on a laptop and the 41-step check |
| [Backend consolidation](BACKEND_CONSOLIDATION.md) | A proposal to fold the two backends into one; not started |
| [Design system](../DESIGN.md) | The storefront's visual language |

## Database design

| Document | Covers |
|---|---|
| [Store database](database/store-db.md) | The 55 tables behind the storefront and admin, grouped by business area, with relationship diagrams |
| [ERP database](database/erp-db.md) | The 52 tables behind the books, with the rules the database itself enforces |
| [Design review](database/review.md) | Whether there are too many tables: what was measured, what was removed, what was left and why |

Both are generated from the code so they cannot drift from it:

```bash
python scripts/docs/store_db.py   # reads the JPA entities in projects/store-api
python scripts/docs/erp_db.py     # replays projects/erp-backend/migrations/sql (needs: pip install pglast)
```

Run the first after changing an entity and the second after adding a migration, and commit the result.

## Keeping these current

- A change to a route, endpoint, permission or setting should update the matching table in `technical/` in the same pull request.
- A new feature gets a section in [Modules](business/modules.md).
- Nothing in this folder may contain a real address, phone number, key or customer detail: the repository is public.
