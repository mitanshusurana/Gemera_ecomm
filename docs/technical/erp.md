# ERP

The book of record: a FastAPI service with its own PostgreSQL database
([projects/erp-backend](../../projects/erp-backend)) and a Next.js web UI
([projects/erp-frontend](../../projects/erp-frontend)). It has its own users and login, separate from the
store API. The system view, including the bridge from the store API, is in [architecture.md](architecture.md).
The tables are in [docs/database/erp-db.md](../database/erp-db.md). What the business still needs is in
[docs/BUSINESS_GAPS.md](../BUSINESS_GAPS.md) and [docs/ZOHO_PARITY.md](../ZOHO_PARITY.md).

## 1. Backend structure

```
projects/erp-backend/
  alembic.ini, migrations/     schema history (section 4)
  requirements.txt, pytest.ini, Dockerfile
  scripts/                     one-off data corrections (SQL and Python)
  tests/                       pytest suite (section 5)
  app/
    main.py                    FastAPI app, CORS, error handlers, /health, start-up tasks
    api/v1/router.py           mounts every router under /api/v1
    api/v1/*.py                one module per area; SQL is written inline with sqlalchemy.text()
    core/                      shared rules and infrastructure
    tax/                       GST, TDS/TCS and compliance rules as pure functions
    einvoice/                  e-invoice and e-way bill providers
    services/                  bank_statement_parser.py
```

How a request is handled:

- There is no ORM model layer. Endpoints run raw SQL against the `caratloop` schema through an async
  SQLAlchemy session from `get_db()` ([database.py](../../projects/erp-backend/app/core/database.py)).
- Request bodies are Pydantic models declared in the router module.
- Every money value is `Decimal`. [money.py](../../projects/erp-backend/app/core/money.py) holds the
  conversion and rounding helpers; columns are `NUMERIC(18,2)`.
- Queries are scoped by `company_id`, taken from the signed-in user.
- Writes call `set_audit_context()` so the database audit trigger can record the user, session and reason.
- Errors are `HTTPException`. `main.py` wraps them as `{"detail": ..., "status": "error"}` and turns any
  other exception into a 500 with no detail.
- In production (`ENVIRONMENT=production`) the interactive docs (`/docs`, `/redoc`, `/openapi.json`) are off.

### `app/core`

| Module | Purpose |
|---|---|
| `config.py` | `Settings` (pydantic-settings) and `validate_runtime()`, which stops start-up on unsafe configuration |
| `database.py` | Engine, session factory, `get_db()`, `set_audit_context()` |
| `security.py` | Password hashing (bcrypt), JWT creation, `get_current_user` |
| `roles.py` | Role names, role groups and the `require()` dependency |
| `user_policy.py` | Rules for creating and changing user accounts |
| `ledger.py` | `assert_journal_balanced()` and `assert_accounts_exist()` (section 3) |
| `periods.py` | Fiscal-year lock: `assert_period_open()` |
| `year_end.py` | Year-end closing arithmetic |
| `balances.py` | Ledger balance arithmetic shared by every report |
| `tenancy.py` | Resolves a company's fiscal year, stock location and unit of measure |
| `costing.py`, `stock.py` | Weighted-average cost of stock; availability checks before an outward movement |
| `money.py`, `pagination.py`, `terms.py`, `aging.py` | Decimal helpers, list paging, payment terms and due dates, age buckets |
| `company.py`, `bank_accounts.py` | Company master and bank/cash account rules |
| `attachments.py` | Rules for stored bill scans, without the database: the 5 MB limit, the type check on the file's leading bytes, file-name clean-up, the download header, which `attachment_url` values count as a stored scan, and which stored files are orphans (`ORPHAN_GRACE_HOURS`, `is_orphaned()`) |
| `mailer.py` | SMTP sending for documents and reminders |
| `runtime_config.py` | The non-secret view of the configuration shown on the Settings page |

### `app/tax`

| Module | Purpose |
|---|---|
| `gst_engine.py` | GST calculation for sales: material and making-charge rates, intra-state or inter-state split |
| `purchase_tax.py` | Purchase invoice tax, including reverse charge |
| `gstin.py` | What a GSTIN says on its own: state code, PAN, check digit |
| `gstr2b.py` | Parses the GSTR-2B JSON and matches it to the ITC register |
| `job_work.py` | Job work rules under CGST s.143: return windows and deemed supply |
| `tds_tcs.py` | TDS s.194Q on purchases and TCS s.206C(1H) on sales; both are off until enabled in settings |
| `compliance.py` | Cash receipt limit (s.269ST) and PAN rules |

### `app/einvoice`

| Module | Purpose |
|---|---|
| `schema.py` | Builds and validates the NIC e-invoice JSON (schema 1.1) from stored invoice rows |
| `provider.py` | The `Provider` protocol and result and error types |
| `nic_provider.py` | The NIC IRP flow as GSPs expose it, over httpx |
| `fake_provider.py` | Deterministic answers for tests and `EINVOICE_PROVIDER=fake` |
| `recovery.py` | Recovers the existing IRN when the portal reports a duplicate |
| `__init__.py` | `get_provider()` picks one from `EINVOICE_PROVIDER` (`nic`, `fake`, or disabled) |

## 2. Routers

Source: [router.py](../../projects/erp-backend/app/api/v1/router.py). The table lists every
`include_router` call in file order. The URL prefix is `/api/v1`, plus the `prefix` given in `router.py`, plus
any prefix set on the `APIRouter` inside the module. "Endpoints" counts the route decorators on that router.

| Module | Router object | URL prefix | Endpoints | Covers |
|---|---|---|---|---|
| [auth.py](../../projects/erp-backend/app/api/v1/auth.py) | `router` | `/api/v1/auth` | 4 | Login, logout, change password, `GET /auth/me` (user and company) |
| [inventory.py](../../projects/erp-backend/app/api/v1/inventory.py) | `router` | `/api/v1/inventory` | 9 | Item master, materials, item stock ledger, opening stock, stock register |
| [production.py](../../projects/erp-backend/app/api/v1/production.py) | `router` | `/api/v1/production` | 8 | Bills of material and production orders, including completion |
| [sales.py](../../projects/erp-backend/app/api/v1/sales.py) | `router` | `/api/v1/sales` | 4 | Sales invoices: create, list, read, cancel by number |
| [gst.py](../../projects/erp-backend/app/api/v1/gst.py) | `router` | `/api/v1/gst` | 9 | Output tax, ITC and RCM registers; GSTR-1 and GSTR-3B data; JSON, Excel and HSN exports |
| [accounting.py](../../projects/erp-backend/app/api/v1/accounting.py) | `router` | `/api/v1/accounting` | 8 | Chart of accounts, account groups, opening balances, journal entries, general ledger, trial balance |
| [reports.py](../../projects/erp-backend/app/api/v1/reports.py) | `router` | `/api/v1/reports` | 10 | Dashboard figures, trial balance, profit and loss, balance sheet, aging, production account, TDS/TCS register, audit trail, reconciliation checks |
| [parties.py](../../projects/erp-backend/app/api/v1/parties.py) | `router` | `/api/v1/parties` | 5 | Party master (customers, vendors, karigars) and GSTIN lookup |
| [ledger.py](../../projects/erp-backend/app/api/v1/ledger.py) | `router` | `/api/v1/ledger` | 4 | Party ledger and receivables, payables and age-wise outstanding |
| [vouchers.py](../../projects/erp-backend/app/api/v1/vouchers.py) | `router` | `/api/v1/vouchers` | 10 | Receipt, payment, contra, journal, credit note and debit note vouchers; open invoices; voucher list and detail |
| [banking.py](../../projects/erp-backend/app/api/v1/banking.py) | `router` | `/api/v1/banking` | 8 | Bank accounts, statement import, reconciliation matching, suggestions, BRS report, booking a statement line |
| [books.py](../../projects/erp-backend/app/api/v1/books.py) | `router` | `/api/v1/books` | 3 | Day book, cash book, bank book |
| [purchases.py](../../projects/erp-backend/app/api/v1/purchases.py) | `router` | `/api/v1/purchases` | 4 | Purchase invoices: create, list, read, amend. `attachment_url` keeps only the URL of a stored scan |
| [job_work.py](../../projects/erp-backend/app/api/v1/job_work.py) | `router` | `/api/v1/job-work` | 9 | Job work challans, receipts, deemed supply, karigar statement, overdue list, ITC-04 |
| [integrations.py](../../projects/erp-backend/app/api/v1/integrations.py) | `router` | `/api/v1/integrations` | 5 | The e-commerce bridge: sales, credit notes, old gold purchases, advances, advance refunds |
| [approval_memos.py](../../projects/erp-backend/app/api/v1/approval_memos.py) | `router` | `/api/v1/approval-memos` | 7 | Approval memos (jangad): create, list, aging, return, convert to invoice, cancel |
| [einvoice.py](../../projects/erp-backend/app/api/v1/einvoice.py) | `router` | `/api/v1/gst` | 8 | e-invoice (IRN) for invoices and credit notes; e-way bill; generate and cancel |
| [users.py](../../projects/erp-backend/app/api/v1/users.py) | `router` | `/api/v1/users` | 4 | User accounts: list, create, amend, reset password |
| [fiscal_years.py](../../projects/erp-backend/app/api/v1/fiscal_years.py) | `router` | `/api/v1/fiscal-years` | 7 | Fiscal years: create, activate, lock, unlock, closing preview, year-end close |
| [gstr2b.py](../../projects/erp-backend/app/api/v1/gstr2b.py) | `router` | `/api/v1/gst` | 5 | GSTR-2B import, reconciliation, summary, create a bill from an entry |
| [lots.py](../../projects/erp-backend/app/api/v1/lots.py) | `router` | `/api/v1/lots` | 6 | Gemstone lots: create, list, read, split, merge, adjust |
| [locations.py](../../projects/erp-backend/app/api/v1/locations.py) | `router` | `/api/v1/stock-locations` | 7 | Stock locations, balances per location, transfers |
| [company.py](../../projects/erp-backend/app/api/v1/company.py) | `router` | `/api/v1/company` | 2 | Company master: read and update |
| [bank_accounts.py](../../projects/erp-backend/app/api/v1/bank_accounts.py) | `router` | `/api/v1/accounting` | 4 | Bank and cash accounts: list, create, update, make default |
| [settings_view.py](../../projects/erp-backend/app/api/v1/settings_view.py) | `router` | `/api/v1/settings` | 1 | Read-only runtime configuration without secrets |
| [insights.py](../../projects/erp-backend/app/api/v1/insights.py) | `router` | `/api/v1/reports` | 4 | Business overview, analysis reports, cash-flow statement, GST annual summary |
| [insights.py](../../projects/erp-backend/app/api/v1/insights.py) | `search_router` | `/api/v1/search` | 1 | Global search across documents and masters |
| [expenses.py](../../projects/erp-backend/app/api/v1/expenses.py) | `router` | `/api/v1/expenses` | 3 | Expenses: list, record, reverse |
| [orders.py](../../projects/erp-backend/app/api/v1/orders.py) | `router` | `/api/v1/orders` | 6 | Quotes, sales orders and purchase orders; status changes and conversion |
| [recurring.py](../../projects/erp-backend/app/api/v1/recurring.py) | `router` | `/api/v1/recurring` | 5 | Recurring profiles: list, create, pause or resume, advance, run due now |
| [mail.py](../../projects/erp-backend/app/api/v1/mail.py) | `router` | `/api/v1/mail` | 7 | E-mail an invoice, order or statement; overdue reminders; mail log and status |
| [controls.py](../../projects/erp-backend/app/api/v1/controls.py) | `router` | `/api/v1/controls` | 8 | Lock date, budgets and bank rules |
| [attachments.py](../../projects/erp-backend/app/api/v1/attachments.py) | `router` | `/api/v1` (no prefix; the paths start with `/attachments`) | 2 | Stored bill scans: upload (which also clears files no bill points at) and download |

33 `include_router` calls, 32 modules, 187 endpoints.

`GET /health` is defined in [main.py](../../projects/erp-backend/app/main.py), outside `/api/v1`.

Authorisation on these routers:

- Every router except `integrations` and `POST /auth/login` depends on `get_current_user`.
- Most reads are open to any signed-in user of the company. Writes add a role guard from
  [roles.py](../../projects/erp-backend/app/core/roles.py): `CAN_POST` (owner, admin, accountant) for
  financial documents, `CAN_MOVE_STOCK` for stock movements, `CAN_AMEND` (owner, admin) for cancelling,
  reversing, opening balances, users and company settings, `CAN_READ_FULL_AUDIT` for the full audit trail.
- `integrations` uses the shared key in `X-Api-Key` instead of a user. Its postings are recorded under a
  service user created on first use.
- `attachments`: the upload needs `CAN_POST`; the download is open to any signed-in user of the company that
  uploaded the file.

### Bridge postings

What each bridge endpoint in `integrations.py` writes. The store side of the same flow is in
[architecture.md](architecture.md), section 4.

| Endpoint | Posting |
|---|---|
| `POST /integrations/ecommerce/sales` | The sales invoice under the shop's number. With a `payment` block, a receipt. With `exchange_credit`, `advance_applied` or `gift_card_applied`, a zero-sum set-off journal on the customer that marks the invoice settled by that amount. With `gift_card_given`, an expense journal that settles the invoice by that amount |
| `POST /integrations/ecommerce/advances` | An on-account receipt (Dr bank or cash, Cr customer) with reference `ADV/<shop reference>`. Used for Treasure plan installments and for the sale of a gift card (`GC-<card code>`), whose customer is the card's buyer, or for a card issued by shop staff the person it was made out to |
| `POST /integrations/ecommerce/advance-refunds` | A payment (Dr customer, Cr bank or cash) with reference `ADVREF/<shop reference>`: a Treasure plan closed early. Answers `already_recorded` when the reference was posted before |
| `POST /integrations/ecommerce/old-gold-purchases` | The reverse-charge purchase of a customer's old gold or silver |
| `POST /integrations/ecommerce/credit-notes` | The credit note, and a refund payment (Dr customer, Cr bank or cash) for the part that went back to the customer in money (`refund_paid`): through the gateway, or over the counter for a counter sale, which names how in `refund_mode` |

- Money side: `is_cash_mode()` is true only for the mode `Cash`. `_money_account_id()` then returns the
  company's cash ledger (the first active account of type Cash by code). Every other mode, and cash when the
  company has no cash ledger, uses the settlement account: `ECOMMERCE_SETTLEMENT_ACCOUNT_CODE`, else the
  default bank account. Receipts, advances, advance refunds and the refund payment of a credit note follow
  this rule. A credit note names its mode in `BridgeCreditNoteRequest.refund_mode` (`Cash`, `UPI`, `Card` or
  `Bank transfer`), which the shop sends only for a counter sale. A web order sends none, so its refund
  leaves the settlement account.
- Gift cards: `_apply_gift_card()` settles the part of a sale paid with a bought card or with return store
  credit. When the payload names a `holder` who is not the buyer of the sale, a journal with reference
  `<invoice no>/GCX/<card reference>` first moves the credit from the holder to the buyer. The set-off
  (reference `<invoice no>/GC/<card reference>`) is capped at what is still outstanding on the invoice. Both
  are skipped when their reference already exists, so a replayed sale posts nothing twice.
- A card issued by shop staff against a counter payment arrives like a bought card: its sale as an advance
  (mode `Cash`, `UPI`, `Card` or `Bank transfer`, so cash goes to the cash ledger) and its use as
  `gift_card_applied`.
- A card the shop gave away arrives as `gift_card_given` (`BridgeGiftCardGiven`: `amount` and `reference`).
  Nothing was received for it, so `_write_off_gift_card()` neither banks it nor sets it off against a
  credit. It posts a journal, Dr the expense ledger `DISC-001` "Gift Cards & Goodwill Given", Cr the
  customer, with reference `<invoice no>/GCF/<card reference>`, and marks the invoice settled by that
  amount. The amount is capped at what is still outstanding, GST on the sale is unchanged, and a reference
  that already exists posts nothing, so a replayed sale is safe.
- `_gift_cards_given_account_id()` creates `DISC-001` the first time it is needed, as an Expense account
  with a debit balance in the Selling & Distribution group (`SELLING`), or in `EXPENSE` when the company has
  no such group. With neither group the request answers 400 and no write-off is posted; the invoice is
  already recorded by then, and a replay of the sale tries the write-off again.
- A card staff issued before the shop's form asked how it was paid for arrives with no block, so that part
  of the invoice stays open until the accountant settles it.

### Bill scans

- `POST /api/v1/attachments?file_name=<name>` stores one file. The request body is the file itself, not a
  multipart form, with its type in `Content-Type`. The limit is 5 MB; a larger body is refused with 413, by
  its declared length before anything is read, or while the stream is counted.
- The type is decided from the file's leading bytes and must match the declared type: PDF, JPEG, PNG or
  WebP. Anything else is refused with 415. The file name is rebuilt from safe characters and given the
  extension of the verified type.
- The file is stored in PostgreSQL, in `caratloop.document_attachments` (migration 0019), so the nightly
  database dump ([deploy/README.md](../../deploy/README.md)) covers it. The table has no audit trigger, because the trigger would copy every file into
  the audit log. The API has no update endpoint and no delete endpoint.
- Files that no bill points at are cleared by the upload itself. A scan is uploaded when it is chosen, before
  its bill is saved, so one that is replaced, removed or never saved belongs to no bill. After storing the
  new file, `upload_attachment` calls `remove_orphaned_attachments()`, which deletes the caller's company's
  files that are older than `ORPHAN_GRACE_HOURS` (24, in `app/core/attachments.py`) and whose URL is on no
  purchase bill. The check reads `purchase_invoices.attachment_url` on every bill, whatever its status,
  fiscal year or company, so a cancelled or amended bill keeps its scan. `is_orphaned()` in
  `app/core/attachments.py` states the same rule in Python for the tests.
- The clean-up runs inside the upload's transaction under a savepoint (`db.begin_nested()`). If it fails,
  only the clean-up is rolled back and a warning is logged; the upload is still committed. Nothing else runs
  it: there is no timer, so files are cleared only when someone uploads a scan.
- The answer carries `url`, always `/api/v1/attachments/<uuid>`. A purchase bill keeps only that value in
  `attachment_url`: `CreatePurchaseInvoiceRequest` turns any other text into NULL, including the invented
  `/uploads/...` paths that older bills hold.
- `GET /api/v1/attachments/{id}` returns the file to a signed-in user of the same company, with
  `X-Content-Type-Options: nosniff` and `Cache-Control: private, no-store`. Another company's id answers 404,
  the same as an id that does not exist.
- On the Purchases page the scan is uploaded as soon as it is chosen, and "View scan" fetches it through
  `attachmentsApi.download` as a blob, because a plain link would not send the `Authorization` header.

## 3. Guards on ledger postings

Two things protect what is written to the ledger: a runtime check on every journal, and tests that compare
the code with the database constraints.

### The ledger invariant

[ledger.py](../../projects/erp-backend/app/core/ledger.py) holds the rule that every journal entry's debits
equal its credits.

- `assert_journal_balanced(db, journal_entry_id, context=...)` is called after the journal lines are inserted
  and before `commit()`. It reads the totals back from the database, not from memory.
- It raises HTTP 500 when debits and credits differ by more than `TOLERANCE` (half a paisa), when the entry
  has fewer than two lines, or when it has none. The surrounding transaction rolls back, so nothing is saved.
- Reading from the database also catches a line that silently vanished: several inserts are written as
  `INSERT ... SELECT ... FROM accounts WHERE code = :code`, which inserts nothing when the code is missing.
- By default it also rewrites the journal header totals from the lines (`sync_header=True`).
- `assert_accounts_exist(db, company_id, codes)` reports missing account codes by name before posting.
- It is called from the modules that post journals: `sales.py`, `purchases.py`, `vouchers.py`,
  `production.py`, `job_work.py` and `integrations.py`.

Any new code that inserts into `journal_entries` and `journal_entry_lines` must call
`assert_journal_balanced` before committing.

[tests/test_ledger_invariant.py](../../projects/erp-backend/tests/test_ledger_invariant.py) tests the guard
itself with a stub session: a balanced entry passes; an unbalanced one, a single-sided one and an empty one
are refused; sub-paisa noise is tolerated; a one-paisa difference is not.
[tests/test_ledger_reconciliation.py](../../projects/erp-backend/tests/test_ledger_reconciliation.py) covers
the reports that read the ledger.

### CHECK-constraint vocabularies

Several columns accept a fixed list of strings through a CHECK constraint. A literal in the code that the
constraint does not allow fails only when that endpoint runs.
[tests/test_check_constraint_vocabularies.py](../../projects/erp-backend/tests/test_check_constraint_vocabularies.py)
catches this offline. It reads the permitted values out of `migrations/sql/*.sql` (the last definition of a
constraint wins) and the written values out of the application source, and compares them.

| Constraint | Column | What the test asserts |
|---|---|---|
| `chk_user_role` | `users.role` | `ALL_ROLES` in `roles.py` equals the permitted set |
| `chk_party_type` | `parties.party_type` | Every party-type alias maps onto a permitted value |
| `chk_sle_transaction_type` | `stock_ledger_entries.transaction_type` | Every stock transaction type the code writes is permitted |
| `chk_je_type` | `journal_entries.entry_type` | Every journal entry type the code writes is permitted |

Adding a new value to one of these vocabularies is therefore two changes: a migration that drops and
re-creates the constraint with the new value, and the code that writes it. The test fails if either is missing.

Related offline guards in the same suite: `test_schema_covers_queries.py`,
`test_inserts_supply_mandatory_columns.py` and `test_sql_parses.py` check the inline SQL against the
migration files, and `test_money_responses_are_decimal.py` checks that money leaves the API as `Decimal`.
`test_attachments.py` compares the file types the API accepts with `chk_attachment_content_type` on
`document_attachments.content_type`, checks that the API offers no endpoint to change or remove a stored
file, and covers the clean-up: the 24-hour grace period, a file on a bill kept however its URL is spelt,
another company's files left alone, a refused upload clearing nothing, a failed clean-up not failing the
upload, and `purchase_invoices` being the only table with an `attachment_url` column.
`test_ecommerce_bridge.py` and `test_company_settings_and_bank_accounts.py` cover the bridge's payload models
(including `refund_mode` on a credit note and `gift_card_given` on a sale) and its choice of money account.

## 4. Migrations

Alembic owns the schema. There are 20 revisions today. `0019_document_attachments` adds the table that holds
bill scans, and the newest, `0020_drop_unused_legacy_tables`, removes four tables from the legacy baseline that
no code used (each only when empty; see [the design review](../database/review.md)).

- Each revision is a pair: a Python file in
  [migrations/versions](../../projects/erp-backend/migrations/versions) and an SQL file with the same number
  in [migrations/sql](../../projects/erp-backend/migrations/sql). The Python file's `upgrade()` reads its SQL
  twin and executes it; `downgrade()` is written by hand in Python.
- `0001_baseline.py` is the exception in naming: its twin is `0001_baseline_legacy.sql`.
- [migrations/env.py](../../projects/erp-backend/migrations/env.py) takes the database URL from
  `ALEMBIC_DATABASE_URL`, then `SYNC_DATABASE_URL`, then `DATABASE_URL` with the async driver removed. The
  `alembic_version` table is kept in the `public` schema, because revision 0001 drops and re-creates the
  `caratloop` schema.
- Never edit a revision that has been applied anywhere. A change is always a new pair with the next number
  and `down_revision` set to the previous one.
- Because the offline tests read `migrations/sql`, the SQL twin is not optional. A change made only in
  Python would be invisible to them.
- In production the `erp-migrate` container runs `alembic upgrade head` before the API starts. Locally:
  `alembic upgrade head` in `projects/erp-backend` with one of the URL variables set.
- A fresh database is built by migrating from empty, never from a dump. The first company and owner are
  seeded separately with [scripts/erp-seed-first-company.sql](../../scripts/erp-seed-first-company.sql)
  (see [deploy/README.md](../../deploy/README.md)).

To add a column or a new CHECK value:

1. Write `migrations/sql/00NN_<name>.sql`.
2. Write `migrations/versions/00NN_<name>.py` that executes it, with a `downgrade()`.
3. Update the code that reads or writes the column.
4. Run the test suite. Run `tests/test_migrations_integration.py` against a scratch PostgreSQL if the change
   touches constraints or triggers.

## 5. Tests

```bash
cd projects/erp-backend
pip install -r requirements.txt pglast
python -m pytest -q
```

- The suite is 61 test files under [tests](../../projects/erp-backend/tests). It needs no database:
  `conftest.py` provides `StubSession`, which records executed statements and replays queued results.
- `pglast` is needed by the tests that parse SQL. It is not in `requirements.txt`; CI installs it separately.
- [tests/test_migrations_integration.py](../../projects/erp-backend/tests/test_migrations_integration.py) is
  the only file that needs a server. It is skipped unless `TEST_DATABASE_URL` is set. It runs
  `alembic downgrade base`, so point it only at a scratch database. The file's docstring gives the Docker
  command.
- CI runs `python -m pytest -q --ignore=tests/test_migrations_integration.py` on every pull request
  (`erp-backend-tests` in [pr-checks.yml](../../.github/workflows/pr-checks.yml)).
- `pytest.ini` sets `asyncio_mode = auto`, so async tests need no marker.

The frontend has no test runner. CI type-checks it (`npx tsc --noEmit -p tsconfig.json`); `npm run build`
also fails on type or lint errors because `next.config.js` does not ignore them.

## 6. Frontend structure

Next.js 14 app router, React 18, Tailwind CSS v3, in `projects/erp-frontend/src`.

```
src/
  app/
    layout.tsx               root layout
    page.tsx                 the login screen, at "/"
    globals.css
    (dashboard)/layout.tsx   RequireAuth + Sidebar + Header around every signed-in page
    (dashboard)/<area>/page.tsx   one client component per screen
  components/
    auth/RequireAuth.tsx     client-side session gate
    ui/                      Sidebar, Header, DataTable, Modal, Toast, GlobalSearch, selects, VoucherModal
    forms/                   SalesInvoiceForm, ProductionOrderForm
    print/TaxInvoicePrint.tsx
    banking/, charts/, dashboard/, einvoice/, mail/
  lib/
    api.ts                   the axios client and one object of calls per backend area
    auth.ts                  token storage, expiry check, logout
    session.ts               the signed-in user from GET /auth/me
    company.ts               the company from GET /auth/me
    fiscal.ts, utils.ts, passwords.ts, quickCreate.ts
    vectorPdfEngine.ts       PDF output for printed documents
```

### Pages

Generated from the `page.tsx` files and the `navigation` array in
[Sidebar.tsx](../../projects/erp-frontend/src/components/ui/Sidebar.tsx). "API objects" are the exports of
`lib/api.ts` the page imports; some pages also call `apiClient` directly.

| URL | File (under `src/app/`) | Sidebar entry (group) | API objects |
|---|---|---|---|
| `/` | `page.tsx` | (none: login screen) | `axios` directly (`POST /auth/login`) |
| `/accounting` | `(dashboard)/accounting/page.tsx` | Accounting (Finance) | `reportsApi`; `apiClient` directly |
| `/banking` | `(dashboard)/banking/page.tsx` | Reconciliation (Banking) | `bankingApi` |
| `/books` | `(dashboard)/books/page.tsx` | Day Book (Books) | `bankingApi`, `booksApi` |
| `/budgets` | `(dashboard)/budgets/page.tsx` | Budgets (Finance) | `controlsApi` |
| `/dashboard` | `(dashboard)/dashboard/page.tsx` | Dashboard (Main) | `apiClient` directly |
| `/expenses` | `(dashboard)/expenses/page.tsx` | Expenses (Operations) | `bankingApi`, `expensesApi`; `apiClient` directly |
| `/fiscal-years` | `(dashboard)/fiscal-years/page.tsx` | Fiscal Years (Finance) | `controlsApi`, `fiscalYearsApi` |
| `/gst` | `(dashboard)/gst/page.tsx` | GST (Finance) | `gstr2bApi`; `apiClient` directly |
| `/gst/exports` | `(dashboard)/gst/exports/page.tsx` | GST & Compliance (Finance) | `gstExportApi`; `apiClient` directly |
| `/inventory` | `(dashboard)/inventory/page.tsx` | Stock Items (Masters) | `locationsApi`; `apiClient` directly |
| `/job-work` | `(dashboard)/job-work/page.tsx` | Job Work (Operations) | `jobWorkApi` |
| `/ledger` | `(dashboard)/ledger/page.tsx` | Ledger (Books) | `ledgerApi`; `apiClient` directly |
| `/locations` | `(dashboard)/locations/page.tsx` | Locations & Transfers (Masters) | `locationsApi` |
| `/lots` | `(dashboard)/lots/page.tsx` | Gemstone Lots (Masters) | `locationsApi`, `lotsApi` |
| `/manufacturing` | `(dashboard)/manufacturing/page.tsx` | Manufacturing (Operations) | `productionApi`; `apiClient` directly |
| `/memos` | `(dashboard)/memos/page.tsx` | Memos (Jangad) (Operations) | `approvalMemosApi` |
| `/orders` | `(dashboard)/orders/page.tsx` | Quotes & Orders (Operations) | `mailApi`, `ordersApi` |
| `/outstanding` | `(dashboard)/outstanding/page.tsx` | Outstanding (Books) | `ledgerApi`, `reportsApi` |
| `/parties` | `(dashboard)/parties/page.tsx` | Parties (Masters) | `partiesApi` |
| `/purchases` | `(dashboard)/purchases/page.tsx` | Purchases (Operations) | `attachmentsApi`, `gstr2bApi`, `ordersApi`, `recurringApi`; `apiClient` directly |
| `/recurring` | `(dashboard)/recurring/page.tsx` | Recurring (Operations) | `bankingApi`, `expensesApi`, `ordersApi`, `recurringApi`; `apiClient` directly |
| `/reports` | `(dashboard)/reports/page.tsx` | Reports (Admin); Audit Trail (Admin) | `insightsApi`; `apiClient` directly |
| `/sales` | `(dashboard)/sales/page.tsx` | Sales (Operations) | `mailApi`, `ordersApi`; `apiClient` directly |
| `/settings` | `(dashboard)/settings/page.tsx` | Settings (Admin) - roles owner, admin | `bankAccountsApi`, `companyApi`, `settingsApi` |
| `/users` | `(dashboard)/users/page.tsx` | Users (Admin) - roles owner, admin | `usersApi` |
| `/vouchers/contra` | `(dashboard)/vouchers/contra/page.tsx` | Contra (Vouchers) | `bankingApi`, `vouchersApi` |
| `/vouchers/credit-note` | `(dashboard)/vouchers/credit-note/page.tsx` | Credit Note (Vouchers) | `vouchersApi`; `apiClient` directly |
| `/vouchers/debit-note` | `(dashboard)/vouchers/debit-note/page.tsx` | Debit Note (Vouchers) | `purchasesApi`, `vouchersApi` |
| `/vouchers/journal` | `(dashboard)/vouchers/journal/page.tsx` | Journal (Vouchers) | `vouchersApi`; `apiClient` directly |
| `/vouchers/payment` | `(dashboard)/vouchers/payment/page.tsx` | Payment (Vouchers) | `bankingApi`, `vouchersApi`; `apiClient` directly |
| `/vouchers/receipt` | `(dashboard)/vouchers/receipt/page.tsx` | Receipt (Vouchers) | `bankingApi`, `vouchersApi`; `apiClient` directly |

32 pages: the login screen and 31 under `(dashboard)`. 32 Sidebar entries.

### Sidebar

`Sidebar.tsx` holds one `navigation` array. Each entry has a name, a path, an icon, a group and optionally
`roles`. Groups render in a fixed order: Main, Masters, Operations, Vouchers, Books, Finance, Banking, Admin.
An entry with `roles` is shown only when the user's role (from `useMe()`) is in the list; today that is
Users and Settings, for `owner` and `admin`. The filter keeps a link out of the menu; the API still refuses
the request for other roles. To add a screen, add the `page.tsx` and one entry in this array.

### `lib/api.ts`

- One axios instance with `baseURL: '/api/v1'`. All URLs are relative, so the same build works behind any
  host name. There is no `NEXT_PUBLIC_API_URL`.
- A request interceptor adds `Authorization: Bearer <token>` from `localStorage` (`caratloop_token`).
- A response interceptor handles 401: it removes the token and user from `localStorage` and sends the
  browser to `/`.
- Calls are grouped in exported objects named after the backend area: `partiesApi`, `ledgerApi`,
  `vouchersApi`, `reportsApi`, `insightsApi`, `expensesApi`, `ordersApi`, `recurringApi`, `mailApi`,
  `controlsApi`, `bankingApi`, `fiscalYearsApi`, `gstr2bApi`, `booksApi`, `purchasesApi`, `attachmentsApi`,
  `gstExportApi`, `itemsApi`, `einvoiceApi`, `approvalMemosApi`, `usersApi`, `authApi`, `companyApi`,
  `bankAccountsApi`, `settingsApi`, `lotsApi`, `locationsApi`, `jobWorkApi`, `productionApi`.
- `attachmentsApi` sends the file as the raw request body and reads a download as a blob. Beside it,
  `attachmentId()` returns the id in a stored-scan URL, or null for any other text, so a bill is never linked
  to a scan that does not exist.
- In production Caddy routes `/api/v1/*` to the API. Elsewhere the rewrite in
  [next.config.js](../../projects/erp-frontend/next.config.js) forwards it to `INTERNAL_BACKEND_URL`.

### Session and company loading

- The login page (`app/page.tsx`) posts to `/auth/login`, stores the token (`caratloop_token`) and the user
  (`caratloop_user`) in `localStorage`, and goes to `/dashboard`.
- `RequireAuth` wraps the dashboard layout. It calls `isAuthenticated()` from `lib/auth.ts`, which checks
  that a token exists and its `exp` claim has not passed, and otherwise redirects to `/?next=<path>`. It does
  not verify the token; the API does.
- `lib/session.ts` exposes `useMe()`. It shows the stored user first, then replaces it with the answer from
  `GET /auth/me`. The role used by the Sidebar and the Users page comes from that answer, not from storage.
- `lib/company.ts` exposes `useCompany()`. It reads the `company` block of the same `GET /auth/me` response
  once, caches it at module level and shares it with the Sidebar, the print components and the Settings form.
  `refreshCompany()` re-reads it after a save and notifies every mounted `useCompany()`.
- `logout()` in `lib/auth.ts` calls `POST /api/v1/auth/logout` so the server ends the session, then clears
  storage.
- Printed documents take seller details from `useCompany()` and lines from the invoice as stored by the API.
  Lines are never recomputed in the browser ([AGENTS.md](../../AGENTS.md)).

## Known gaps

- Nothing in the application creates the first company or owner. `ADMIN_EMAIL` and `ADMIN_PASSWORD` are only
  validated at start-up; the seed script must be run once.
- `nic_provider.py` documents what is not implemented: direct IRP access without a GSP (the RSA/AES layer),
  "get IRN details by IRN", "get e-way bill details" and IRN generation with an e-way bill in one call.
- The `R2_*` settings in `config.py` are not read by any other module. Bill scans go into PostgreSQL, which
  makes the database and its nightly dump larger with every scan.
- A bill scan is uploaded as soon as it is chosen, and a file no bill points at is deleted by a later upload
  once it is 24 hours old. A bill form left open longer than that after its scan was chosen can therefore be
  saved pointing at a file that is gone: the bill keeps the URL, and "View scan" answers that the scan is no
  longer on file. Saving a bill does not check that the file still exists.
- The clean-up has no timer and no delete endpoint. An orphan stays until the company's next upload.
- Only purchase bills can carry a scan. Sales invoices, expenses and vouchers cannot. The clean-up relies on
  that: a second column holding an attachment URL must be added to its `NOT EXISTS` check.
- The refund payment of a counter sale is a ledger entry only. The bridge posts it from the cash or
  settlement ledger; the money itself is handed back by shop staff.
- A gift card that shop staff issued before the shop's form asked how it was paid for reaches the bridge
  with no block, so that part of the web invoice stays open. A card that was spent, restored by a cancelled
  order and then spent by a different customer needs a manual journal to move the credit between the two
  parties.
- The ledger `DISC-001` is created by the bridge, not by a migration, so it is absent from a company's chart
  of accounts until the first free gift card is spent. Its code and name are fixed in
  `GIFT_CARDS_GIVEN_ACCOUNT`; a company that already uses `DISC-001` for something else gets these postings
  on that account.
- The gift card write-off is covered by a test of its payload model and of the account's type only; the
  posting itself has not run against a database in the test suite.
- `GSTIN_API_KEY` and `SUREPASS_TOKEN` are read with `os.environ` in `parties.py`, not through `Settings`,
  so they do not appear in `GET /settings/runtime`.
- The Sidebar entry "Audit Trail" links to `/reports`; the reports page chooses its tab from component state,
  so the link cannot open the audit tab directly (noted in a comment in `Sidebar.tsx`).
- The docstring of `integrations.py` and `docs/BACKEND_CONSOLIDATION.md` call the store API folder
  `backend/`. It is `projects/store-api/`.
- The frontend has no automated tests.
- The image's default command starts four uvicorn workers; the production compose file overrides it to one.
  `recurring_loop()` runs once per worker process.
