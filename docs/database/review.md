# Database design review

Written 21 December 2026 for the owner, who asked whether the two databases have too many tables. It records what
was measured, what was cleaned up, and what was deliberately left alone. The table-by-table reference is in
[store-db.md](store-db.md) and [erp-db.md](erp-db.md).

## 1. The short answer

- The store database has **55 tables and every one is used** by running code. None can be dropped without removing
  a feature. (It also has 11 small list tables that belong to those 55; see 4.3. A 56th table, for the journal
  guides, was added after this review.)
- The production store database was compared with the code and holds **nothing left over**: no stray table, no
  stray column.
- The ERP database had **56 tables, of which 4 were unused**. Migration `0020` drops them, leaving 52.
- The number of tables is not what makes the design feel heavy. Three other things do, and they are listed in
  section 4: one very wide `products` table, two databases that describe the same business, and a store schema
  with no change history (checked since, and clean: see 4.3).

## 2. How this was measured

Opinions about a schema are cheap, so each claim here comes from a count.

| Question | How it was answered |
|---|---|
| Is a store table used? | For each of the 55 entities, count the classes that use it outside its own repository, DTO and mapper. Every entity had at least one service using it. |
| Is a product column used? | For each of the 142 fields on `products`, search the store API logic, the admin and the storefront. None was unused everywhere; 6 are typed into the admin form and then never shown or computed with. |
| How full is `products`? | Read the 33 live products through the public API: of 131 fields in the public record, 28 were filled on at least one product and 103 on none. |
| Is an ERP table used? | For each table, search the ERP code and every SQL function, view and trigger in the migrations. |

One table shows why the last check needs care. `document_counters` is named in no Python file, which made it look
dead. It is in fact written by the SQL function `next_document_number`, which five modules call to number
approval memos, job work challans, stock transfers, lots and parties. Dropping it would have stopped all of them.
A table is unused only when nothing reaches it by any route.

## 3. Why there are this many tables

A table holds one kind of thing. The store software does many kinds of things, and the owner has said all of them
stay. Each needs its own records:

| Area | Tables | Count |
|---|---|---|
| Catalogue | `products`, `categories`, `stone_details`, `metal_details`, `certificates`, `reviews`, `user_product_views`, `stock_notifications` | 8 |
| Customers and sign-in | `users`, `addresses`, `refresh_tokens`, `wishlists`, `email_subscriptions` | 5 |
| Cart, orders, invoices | `carts`, `cart_items`, `orders`, `order_items`, `invoices`, `invoice_lines`, `invoice_sequences`, `coupons` | 8 |
| Returns | `return_requests`, `return_lines`, `return_sequences` | 3 |
| Quotes and enquiries | `rfq_requests`, `rfq_items`, `rfq_quotes`, `custom_inquiries` | 4 |
| Gift cards, savings plan, loyalty | `gift_cards`, `treasure_chest_accounts`, `treasure_installments`, `loyalty_transactions` | 4 |
| Old gold, repairs, appointments | `exchange_requests`, `exchange_request_events`, `exchange_sequences`, `repair_jobs`, `repair_job_events`, `repair_sequences`, `appointments` | 7 |
| Stores and stock | `stores`, `product_stocks`, `stock_transfers`, `stock_transfer_lines`, `stock_takes`, `stock_take_lines`, `stock_sequences` | 7 |
| Rates and settings | `metal_rates`, `global_settings`, `email_templates` | 3 |
| Messages and logs | `email_notifications`, `notification_logs`, `audit_logs` | 3 |
| Growth and ERP link | `leads`, `social_posts`, `erp_sync_events` | 3 |

Most features take two or three tables for a plain reason: a document with lines needs a header table and a line
table (an order and its items, a transfer and its lines), and anything with a printed number needs a counter.
Folding these together would not remove the information; it would only hide it inside wider rows or free-text
columns, where the database can no longer check it.

A rule worth keeping: **count features, not tables.** If the table count feels too high, the honest question is
which feature to switch off. Removing the old-gold exchange would remove three tables; removing per-store stock
would remove seven.

## 4. What is actually clumsy

### 4.1 `products` is one table with 142 columns

It holds every kind of item: loose stones, lots, rough, jewellery, idols and carvings, bead strands, components
and sets. Each kind uses its own columns (an idol has `mudra` and `vahana`, a strand has `bead_size_mm`), so any
one product leaves most of the row empty. The 33 live stones fill 28 fields.

Options, and what each costs:

| Option | Gain | Cost |
|---|---|---|
| Leave it | Nothing to migrate. Empty columns cost almost nothing in PostgreSQL. Filters and feeds read one table. | The table is hard to read, and the admin form has to hide most fields. |
| One table per item type (`product_idols`, `product_strands`, ...) | Each table is short and clear. | Six to eight more tables and a join on every read: more tables, not fewer. |
| Move the rare type-specific fields into one JSON column | The table loses most of its rarely used columns. New attributes need no schema change. | The database stops checking those values, and filtering or reporting on them gets harder. |

Recommendation: **leave it for now.** The catalogue is 33 loose stones; the columns that look like clutter belong
to item types that have no stock yet. Revisit when idols, strands or sets are actually listed: at that point the
real usage will show which fields matter, and the JSON option can be applied to the ones that are only ever
displayed. Splitting now would be work spent on a guess.

### 4.2 Two databases describe the same business

| Thing | Store database | ERP database |
|---|---|---|
| Customer | `users` | `parties` |
| Item | `products` | `materials` |
| Stock | `products.stock`, `product_stocks` | stock ledger by location |
| Sale | `orders`, `invoices` | `sales_invoices`, `journal_entries` |

This is the largest source of duplication, and it is a decision, not an accident: the ERP is the books of record
and stays in Python, and the store sends it finished documents over the bridge (see
[BACKEND_CONSOLIDATION.md](../BACKEND_CONSOLIDATION.md)). The cost is real: two stock figures that can drift, and
two customer lists matched by e-mail and phone. Merging the two would be the only change that removes tables by
the dozen, and it is a rewrite of months, not a clean-up. It is not recommended while there are no sales to
justify it.

### 4.3 The store schema has no history

The ERP changes its schema through numbered migrations: every change is a file, reviewed and replayable. The
store lets Hibernate add tables and columns when the API starts (`ddl-auto=update`). Hibernate adds but never
removes, so a column deleted from the code would stay in the production database for good, and there is no
record of when a column appeared or why.

That risk was checked on 21 December 2026, with the owner's permission, by reading the table and column names
of the production store database (structure only, no rows) and comparing them with the code:

| Result | Count |
|---|---|
| Tables in the database | 66 |
| of which one per entity | 55 |
| of which list tables (see below) | 11 |
| Tables that no entity accounts for | 0 |
| Columns that no entity field accounts for | 0 |
| Entity fields with no column | 0 |

So there are **no leftovers**: the live schema is exactly what the code describes. The fear was reasonable and
turned out to be unfounded, which is why it was measured before anything was "cleaned".

The 11 list tables are not extra design. When one record holds a list of plain values, the list is kept in a
small side table: a product's photos (`product_images`), styles, occasions, keywords, specifications and
customisation options; an e-mail template's placeholders; the values merged into a sent e-mail; and the
products on a wishlist. Five of them, all belonging to `products`, held no rows on that day.
[store-db.md](store-db.md) lists each one under its owning table. It had been naming ten of them wrongly
(`products_images` for `product_images`); the comparison exposed that and the generator is corrected.

Recommendation: no migration tool for the store yet. Adopt one on the day a column or table has to be removed
or renamed, because that is the first change Hibernate cannot make by itself.

### 4.4 Smaller points

| Point | Assessment |
|---|---|
| Five counter tables (`invoice_sequences`, `return_sequences`, `repair_sequences`, `exchange_sequences`, `stock_sequences`) | Could be one table keyed by series. It would save four tables and change nothing a user sees. Not worth doing: the invoice counter must stay gapless for GST, and moving it risks the one number series that matters. |
| Two timeline tables (`exchange_request_events`, `repair_job_events`) | Same shape, could be one. Saves one table. Not worth the migration. |
| `certificates` | Read by the certificate lookup page, but nothing writes to it; the page falls back to the report number on the product. Either add a screen to record certificates or remove the table with the feature. A product decision, not a database one. |
| `email_notifications` and `notification_logs` | Look alike but differ: the first is the queue of e-mails with their content, the second is the delivery record across e-mail, SMS and WhatsApp. Keep both. |
| Status columns are free text | `orders.status`, `gift_cards.status` and others accept any string; only the code keeps them valid. The ERP uses CHECK rules for this. Adding them to the store needs migrations (4.3) first. |
| `cost_centers` and `credit_notes` in the ERP | No screen or code fills them, but live tables point at them (journal lines carry a cost centre; the GST register carries a credit note link), so they stay. |

## 5. What was changed

- ERP migration [`0020_drop_unused_legacy_tables`](../../projects/erp-backend/migrations/sql/0020_drop_unused_legacy_tables.sql)
  drops `payment_receipts`, `payment_allocations`, `debit_notes` and `job_work_orders`. They came from the legacy
  baseline; receipts, payments and debit notes are journal entries in this ERP, and job work runs on the challan
  tables. Each is dropped only when it holds no rows; a table with rows is left in place and a warning is logged.
  On a test database with the full schema the migration removed all four (56 tables to 52), and a table given one
  row was kept.
- Nothing was changed in the store database.

## 6. Rules for the next change

1. A new feature may add tables. A new table needs a reason a column could not serve.
2. A document with lines gets a header table and a line table. Do not store lines as text or JSON.
3. Before dropping a table or column, search the code, the SQL functions, views and triggers, and the screens.
   Then check that it is empty. Then drop it in a migration that refuses to lose data.
4. Money, quantities and statuses get typed columns the database can check. Free-form details that are only
   displayed may share a JSON column.
5. After changing a store entity run `python scripts/docs/store_db.py`; after an ERP migration run
   `python scripts/docs/erp_db.py`. Commit the result with the change.
