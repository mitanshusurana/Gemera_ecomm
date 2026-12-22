# Admin

The back office: an Angular 20 single-page app in [projects/admin](../../projects/admin), served as static
files by nginx. It calls the same store API as the storefront ([store-api.md](store-api.md)) with a staff
JWT. The system view is in [architecture.md](architecture.md).

## 1. Folder structure

```
projects/admin/
  tailwind.config.js       admin's own Tailwind config (teal primary colour)
  tsconfig.app.json
  src/
    index.html, main.ts, styles.css
    environments/          environment.ts (dev), environment.prod.ts (placeholders)
    app/
      app.component.ts     root component (router outlet)
      app.config.ts        providers: router, HttpClient with authInterceptor, toastr, INR locale
      app.routes.ts        login, the layout shell and every page route
      layout/admin-layout/ the shell: side navigation and top bar
      pages/               one folder per page; most have a .ts and a .html file
      pages/stock/stock.routes.ts   child routes of /stock
      services/            API clients
      core/                pure helpers shared by pages (section 4)
      guards/              auth.guard.ts, permission.guard.ts
      interceptors/        auth.interceptor.ts
      components/          period picker and two chart components
```

Differences from the storefront:

- No SSR. The build output `dist/admin/browser` is copied into an nginx image
  ([docker/admin.Dockerfile](../../docker/admin.Dockerfile), [docker/nginx-custom.conf](../../docker/nginx-custom.conf)).
- Templates are mostly separate `.html` files, not inline strings.
- It has its own [tailwind.config.js](../../projects/admin/tailwind.config.js) and
  [styles.css](../../projects/admin/src/styles.css). The storefront design rules in `DESIGN.md` do not apply.
- `app.config.ts` registers the `en-IN` locale and sets `DEFAULT_CURRENCY_CODE` to `INR`, so the bare
  `currency` pipe prints rupees.

Run and build commands are in [README.md](../../README.md) ("Admin").

## 2. Routes and permission keys

Sources: [app.routes.ts](../../projects/admin/src/app/app.routes.ts) and
[stock.routes.ts](../../projects/admin/src/app/pages/stock/stock.routes.ts). Component files are under
`projects/admin/src/app/`.

| Path | Component file | Guard / permission key | Purpose |
|---|---|---|---|
| `/login` | `pages/login/login.component.ts` | none | Staff sign-in |
| `/` | `layout/admin-layout/admin-layout.component.ts` | `authGuard` (any staff role) | Layout shell (side navigation, top bar); parent of every page below |
| `/dashboard` | `pages/dashboard/dashboard.component.ts` | `dashboard.read` | Home: period KPIs, revenue and orders over time, best sellers, low stock, recent orders |
| `/analytics` | `pages/analytics/analytics.component.ts` | `dashboard.read` | Analytics: KPIs, series, breakdowns, top products, stock, CSV export |
| `/appointments` | `pages/appointments/appointment-list.component.ts` | `appointments.write` | Appointments desk: day view per store, status, assignment, rescheduling |
| `/repairs` | `pages/repairs/repair-list.component.ts` | `repairs.write` | Repair jobs: status, estimate, assignment, payment, job card and invoice PDFs |
| `/inquiries` | `pages/inquiries/inquiry-list.component.ts` | `inquiries.write` | Custom design inquiries and builder quote requests, and their status; "Create sale" opens the counter sale with the customer and the idea filled in |
| `/reviews` | `pages/reviews/review-list.component.ts` | `reviews.write` | Review moderation: filter by status, approve, reject with a staff note, delete |
| `/leads` | `pages/leads/lead-list.component.ts` | `leads.read` | Leads pipeline with stages and ready first messages |
| `/social` | `pages/social/social-queue.component.ts` | `social.write` | Social post queue: approve, cancel, mark published |
| `/customers` | `pages/customers/customer-list.component.ts` | `customers.read` | Customer list with loyalty ledger and adjustments |
| `/categories` | `pages/categories/categories.component.ts` | `categories.write` | Category tree and item types |
| `/products` | `pages/product-list/product-list.component.ts` | `products.read` | Product list: filters, drafts, scanner, publish and unpublish, feed status |
| `/products/labels` | `pages/product-labels/product-labels.component.ts` | `labels.print` | Print view for product labels with QR codes |
| `/products/quick` | `pages/product-quick/product-quick.component.ts` | `products.write` | Quick capture: create a draft from a photo, category and a few facts |
| `/products/new` | `pages/product-add/product-add.component.ts` | `products.write` | Full product form (create), including the "Made to order" and "Leave out of the shopping feeds" ticks |
| `/products/edit/:id` | `pages/product-add/product-add.component.ts` | `products.write` | Full product form (edit) |
| `/certificates` | `pages/certificates/certificate-list.component.ts` | `products.write` | Certificate register: search by report number, add, edit and delete a certificate, upload its report (PDF or picture), link it to a product by SKU, open the storefront's verify page for it |
| `/rates` | `pages/rates/metal-rates.component.ts` | `rates.write` | Metal rates: live feed, today's board, lock, reprice, provider settings |
| `/stock` | `pages/stock/stock.routes.ts` | `stock.read` | Parent of the stock area; children come from `stock.routes.ts` |
| `/stock` | `pages/stock/stock-overview.component.ts` | `stock.read` (inherited) | Stock by location: warehouse or a store counter |
| `/stock/transfers` | `pages/stock/stock-transfer-list.component.ts` | `stock.read` (inherited) | Stock transfers, newest first |
| `/stock/transfers/new` | `pages/stock/stock-transfer-form.component.ts` | `stock.read` (inherited) | New transfer between warehouse and stores |
| `/stock/transfers/:id` | `pages/stock/stock-transfer-detail.component.ts` | `stock.read` (inherited) | Transfer detail: dispatch, receive, cancel |
| `/stock/takes` | `pages/stock/stock-take-list.component.ts` | `stock.read` (inherited) | Stock takes: past and open counts, open a new one |
| `/stock/takes/:id` | `pages/stock/stock-take-count.component.ts` | `stock.read` (inherited) | Counting screen with SKU box and camera scanner |
| `/orders` | `pages/order-list/order-list.component.ts` | `orders.read` | Order list with status chips; a "Counter" mark on counter sales and "To make, due" with the date on a made-to-order order that is `PAID` or `PROCESSING` |
| `/orders/counter` | `pages/counter-sale/counter-sale.component.ts` | `orders.write` | Counter sale: where the pieces are taken from (main stock or a shop), scan or search pieces, add a custom piece by description and price, price and discount, customer, payment mode; saves an order and offers its invoice. Opened from Inquiries it arrives filled in and closes that enquiry on saving |
| `/orders/:id` | `pages/order-detail/order-detail.component.ts` | `orders.read` | Order detail: status changes, shipping, notes, invoice, refund, ERP sync; payment reference, "Sold at the counter", the workshop due date and the making days per line |
| `/returns` | `pages/returns/return-list.component.ts` | `orders.write` | Returns desk (RMA): approve, reject, receive, resolve |
| `/rfqs` | `pages/rfq-list/rfq-list.component.ts` | `rfq.write` | Quote requests |
| `/rfqs/:id` | `pages/rfq-detail/rfq-detail.component.ts` | `rfq.write` | Quote request detail: quote, negotiate, accept, reject, cancel |
| `/treasure` | `pages/treasure-plans/treasure-plan-list.component.ts` | `treasure.write` | Treasure plan accounts: record cash, skip a month, close with the amount paid back; shows the recorded settlement of a closed plan |
| `/stores` | `pages/stores/store-list.component.ts` | `stores.write` | Store locations |
| `/gift-cards` | `pages/gift-cards/gift-card-list.component.ts` | `giftcards.write` | Gift cards: list, issue (the form asks how the card was paid for: cash, UPI, card, bank transfer, or given by the shop), disable |
| `/exchange` | `pages/exchange/exchange-list.component.ts` | `exchange.write` | Old gold exchange desk: receive, assay, credit, reject |
| `/coupons` | `pages/coupons/coupon-list.component.ts` | `coupons.write` | Coupons |
| `/journal` | `pages/journal/journal-list.component.ts` | `products.write` | Journal guides: list with drafts, write and edit a guide (title, slug, topic, reading time, summary, body), publish or unpublish, delete |
| `/settings` | `pages/settings/settings.component.ts` | `settings.read` | Global settings: company, tax, currency, home page, messaging, the public policy texts and grievance officer, review of automated social posts and others |
| `/logs` | `pages/audit-logs/audit-log.component.ts` | `logs.read` | Audit log |
| `/notifications` | `pages/notifications/notification-list.component.ts` | `logs.read` | Messaging log, channel status and a test-send form |
| `/system-maintenance` | `pages/system-maintenance/system-maintenance.component.ts` | `maintenance.write` | System health figures (CPU, memory, uptime) and a statement of how backups are taken; it starts nothing |
| `/staff` | `pages/staff/staff-list.component.ts` | `staff.manage` | Staff accounts: create, change role, deactivate, reset password |
| (empty path under the shell) | (redirect) |  | Redirects to `dashboard` |
| `/**` | (redirect) |  | Any unknown path redirects to `login` |

39 entries in `app.routes.ts` (35 with a permission key) and 6 in `stock.routes.ts`. `orders/counter` is
declared before `orders/:id`, so the word "counter" is never read as an order id.

How the guards work:

- [auth.guard.ts](../../projects/admin/src/app/guards/auth.guard.ts) runs on the layout shell. It requires a
  token that is present, well-formed and unexpired, waits for `GET /auth/me/permissions`, and rejects the
  customer role (`USER`). A rejected user is sent to `/login`.
- [permission.guard.ts](../../projects/admin/src/app/guards/permission.guard.ts) runs on each page with one
  key. A user without the key is redirected to `landingPage()`: the first page in a fixed order that the user
  may open.
- The six `/stock` child routes declare no guard of their own. They inherit `permissionGuard('stock.read')`
  from the parent `stock` route. Write actions on those pages need `stock.write` on the API.
- The side navigation in
  [admin-layout.component.html](../../projects/admin/src/app/layout/admin-layout/admin-layout.component.html)
  shows each link only when `can('<key>')` is true, using the same keys as the routes.
- Buttons inside a page that need a stronger key (refund, ERP sync, settings save) are hidden with
  `AuthService.can()`. The API checks again in every case.

The keys are listed in [permissions.ts](../../projects/admin/src/app/core/permissions.ts) and must match
`StaffPermissions.ALL` in the store API. Both lists hold the same 34 keys. Which role holds which key is
decided only on the server ([StaffPermissions.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/StaffPermissions.java)).

## 3. Services and API paths

Paths are relative to `environment.apiUrl`, which ends in `/api/v1`. The access rule for each path is in the
endpoint table of [store-api.md](store-api.md).

| File | Calls |
|---|---|
| `admin-maintenance.service.ts` | `GET /admin/health` |
| `analytics.service.ts` | `GET /admin/analytics/overview`, `GET /admin/analytics/series`, `GET /admin/analytics/breakdown`, `GET /admin/analytics/products/top`, `GET /admin/analytics/stock`, `GET /admin/analytics/export` |
| `appointment.service.ts` | `GET /appointments`, `GET /appointments/slots`, `PUT /appointments/{id}/status`, `PUT /appointments/{id}/assign`, `PUT /appointments/{id}/reschedule` |
| `auth.service.ts` | `POST /auth/login`, `GET /auth/me/permissions` |
| `certificate.service.ts` | `GET /admin/certificates`, `GET /admin/certificates/{id}`, `POST /admin/certificates`, `PUT /admin/certificates/{id}`, `DELETE /admin/certificates/{id}`, `POST /products/upload-image` (the report file, with upload progress) |
| `counter-sale.service.ts` | `GET /stores` (the public list of shops), `POST /admin/counter-sales/quote`, `POST /admin/counter-sales` |
| `coupon.service.ts` | `GET /admin/coupons`, `POST /admin/coupons`, `PUT /admin/coupons/{id}`, `DELETE /admin/coupons/{id}` |
| `customer.service.ts` | `GET /admin/users`, `GET /admin/customers/{id}/loyalty`, `POST /admin/customers/{id}/loyalty/adjust` |
| `exchange.service.ts` | `GET /admin/exchange`, `GET /admin/exchange/{id}`, `POST /admin/exchange/{id}/receive`, `POST /admin/exchange/{id}/assay`, `POST /admin/exchange/{id}/credit`, `POST /admin/exchange/{id}/reject`, `POST /admin/exchange/{id}/cancel`, `POST /admin/exchange/{id}/erp-sync`, `GET /exchange/quote` |
| `gift-card.service.ts` | `GET /admin/gift-cards`, `POST /admin/gift-cards` (with `paymentMode` and `paymentReference`), `POST /admin/gift-cards/{id}/disable` |
| `growth.service.ts` | `GET /admin/leads`, `GET /admin/leads/summary`, `POST /admin/leads`, `PUT /admin/leads/{id}`, `POST /admin/leads/{id}/stage`, `GET /admin/social-posts`, `GET /admin/social-posts/status`, `POST /admin/social-posts`, `PUT /admin/social-posts/{id}`, `POST /admin/social-posts/{id}/approve`, `POST /admin/social-posts/{id}/cancel`, `POST /admin/social-posts/{id}/mark-published` |
| `journal.service.ts` | `GET /admin/journal`, `POST /admin/journal`, `PUT /admin/journal/{id}`, `DELETE /admin/journal/{id}` |
| `metal-rate.service.ts` | `GET /metal-prices/today`, `GET /metal-prices/history`, `GET /admin/metal-rates/live`, `POST /admin/metal-rates/lock`, `POST /admin/metal-rates/reprice`, `POST /admin/products/price-preview` |
| `notification.service.ts` | `GET /admin/notifications`, `GET /admin/notifications/channels`, `GET /admin/notifications/events`, `POST /admin/notifications/test` |
| `order.service.ts` | `GET /orders`, `GET /orders/stats`, `GET /orders/{id}`, `PUT /orders/{id}/status`, `PUT /orders/{id}/ship`, `PUT /orders/{id}/tracking`, `PUT /orders/{id}/notes`, `GET /orders/{id}/invoice`, `POST /orders/{id}/erp-sync` |
| `product.service.ts` | `GET /products`, `POST /products/quick`, `POST /products/{id}/publish`, `POST /products/{id}/unpublish`, `GET /admin/feeds/status`, `GET /products/{id}`, `GET /products/sku/{sku}`, `GET /admin/inventory/low-stock`, `GET /admin/inventory/incomplete`, `PUT /admin/inventory/cost-prices`, `POST /products`, `PUT /products/{id}`, `DELETE /products/{id}`, `POST /products/upload-image`, `POST /products/upload-video` |
| `repair.service.ts` | `GET /admin/repairs`, `GET /admin/repairs/stats`, `GET /admin/repairs/{id}`, `PUT /admin/repairs/{id}/status`, `PUT /admin/repairs/{id}/estimate`, `PUT /admin/repairs/{id}/assign`, `PUT /admin/repairs/{id}/payment`, `PUT /admin/repairs/{id}/notes`, `GET /admin/repairs/{id}/job-card.pdf`, `GET /admin/repairs/{id}/invoice.pdf` |
| `return.service.ts` | `GET /admin/returns`, `GET /admin/returns/stats`, `GET /admin/returns/{id}`, `PUT /admin/returns/{id}/approve`, `PUT /admin/returns/{id}/reject`, `PUT /admin/returns/{id}/receive`, `PUT /admin/returns/{id}/resolve` |
| `review.service.ts` | `GET /admin/reviews`, `POST /admin/reviews/{id}/approve`, `POST /admin/reviews/{id}/reject`, `DELETE /admin/reviews/{id}` |
| `rfq.service.ts` | `GET /rfq/requests`, `GET /rfq/requests/{id}`, `POST /rfq/requests/{id}/quote`, `POST /rfq/requests/{id}/negotiate`, `POST /rfq/requests/{id}/accept`, `POST /rfq/requests/{id}/reject`, `POST /rfq/requests/{id}/cancel` |
| `setting.service.ts` | `GET /admin/settings`, `PUT /admin/settings` |
| `staff.service.ts` | `GET /admin/staff`, `GET /admin/staff/roles`, `POST /admin/staff`, `PUT /admin/staff/{id}/role`, `PUT /admin/staff/{id}/active`, `POST /admin/staff/{id}/reset-password` |
| `stock.service.ts` | `GET /admin/stock/summary`, `GET /admin/stock/products/{productId}`, `GET /admin/stock/warehouse`, `GET /admin/stock/stores/{storeId}`, `GET /admin/stock/transfers`, `GET /admin/stock/transfers/{id}`, `POST /admin/stock/transfers`, `POST /admin/stock/transfers/{id}/dispatch`, `POST /admin/stock/transfers/{id}/receive`, `POST /admin/stock/transfers/{id}/cancel`, `GET /admin/stock/takes`, `GET /admin/stock/takes/{id}`, `POST /admin/stock/takes`, `POST /admin/stock/takes/{takeId}/count`, `GET /admin/stock/takes/{takeId}/variance`, `POST /admin/stock/takes/{takeId}/close`, `POST /admin/stock/takes/{takeId}/cancel`, `PUT /admin/inventory/erp-codes` |
| `store.service.ts` | `GET /admin/stores`, `POST /admin/stores`, `PUT /admin/stores/{id}`, `DELETE /admin/stores/{id}` |
| `treasure.service.ts` | `GET /treasure/accounts`, `POST /treasure/accounts/{id}/payment`, `POST /treasure/accounts/{id}/skip`, `POST /treasure/accounts/{id}/close` (body: the amount paid back, how, the reference and a note) |

25 service files; 153 distinct calls.

The counter sale page also uses `product.service.ts` (`GET /products/sku/{sku}` for a scanned label, then
`GET /products` for a name search), `stock.service.ts` (`GET /admin/stock/products/{productId}`) and
`order.service.ts` (`GET /orders/{id}/invoice`). Its totals come from
`POST /admin/counter-sales/quote`, called again, after a short pause, each time a line or the discount
changes; the page does no tax arithmetic of its own. On opening, the page asks `GET /stores` for the shops
and, when it has any, shows "Pieces taken from" with "Main stock" first; the chosen shop travels as `storeId`
and stays selected for the next sale.

Each line of the bill shows what the chosen place holds. With "Main stock" it is the product's own stock
figure. With a shop chosen, the page asks `GET /admin/stock/products/{productId}` for each line, when a piece
is added and when the shop is changed, and shows that shop's count (0 when the shop has no row for the
piece). A quantity above the count is marked on the line. A lookup that fails leaves the count blank; the API
checks the shop's count again when the sale is saved.

"Or add a custom piece" adds a line with no product: a description (at most 250 characters, printed on the
invoice), a price, and optionally the days needed to make it. Such a line travels with `description` and
`makingDays` and no `productId`.

"Create sale" on the Inquiries page navigates to `/orders/counter` with the enquiry's id, name, e-mail, phone
and idea in the router's navigation state, not in the address. The counter sale page reads them from
`history.state`, fills in the customer and the description of a custom piece, shows a notice that recording
the sale closes the enquiry, and sends the id as `inquiryId`. "New sale" clears the link.

The certificates page uploads the report as soon as a file is chosen and saves only the returned address
with the certificate. Before uploading it checks the type (PDF, JPEG, PNG or WebP) and the size (10 MB). The
journal page suggests a slug from the title of a new guide, tidies a typed slug, and counts the headings,
paragraphs and words of the body as the storefront will read them.

The settings page keeps `socialAutoPublish` as a checkbox ("Publish automated posts without review"). The
API stores every setting as text, so the page turns the stored `true` or `false` into the tick on load and
back into text on save; anything but `true` is off. The product form sends `excludeFromFeeds` ("Leave out of
the shopping feeds") with the rest of the product.

Pages that call `HttpClient` directly, without a service:

| File | Calls |
|---|---|
| `pages/audit-logs/audit-log.component.ts` | `GET /admin/logs` |
| `pages/categories/categories.component.ts` | `GET /admin/categories`, `PUT /admin/categories/{editingId}`, `POST /admin/categories`, `DELETE /admin/categories/{id}` |
| `pages/dashboard/dashboard.component.ts` | `GET /admin/analytics/kpis` |
| `pages/inquiries/inquiry-list.component.ts` | `GET /inquiries`, `PATCH /inquiries/{id}/status` |
| `pages/product-add/product-add.component.ts` | `GET /admin/categories` |
| `pages/product-quick/product-quick.component.ts` | `GET /admin/categories` |

`product.service.ts` also builds the three public feed URLs (`/feeds/google.xml`, `/feeds/facebook.csv`,
`/feeds/products.csv`) for display; it does not fetch them.

### Session and interceptor

- [auth.service.ts](../../projects/admin/src/app/services/auth.service.ts) signs in with `POST /auth/login`
  and stores the token under `admin_token` and the user under `admin_user` in `localStorage`.
- `isAuthenticated()` decodes the JWT without verifying it and clears the session when it is malformed or
  past `exp`.
- `ensurePermissions()` loads `GET /auth/me/permissions` once per session and caches the result in a signal.
  `can(key)` reads that cache and is false until it has loaded. `app.config.ts` warms the cache at start-up
  when a token exists.
- [auth.interceptor.ts](../../projects/admin/src/app/interceptors/auth.interceptor.ts) adds the bearer token
  to every request. A 401 calls `logout()`. A 403 is passed to the page, which reports it.
- There is no refresh-token flow in the admin. When the token expires the user signs in again.

### Runtime configuration

[environment.prod.ts](../../projects/admin/src/environments/environment.prod.ts) holds `PLACEHOLDER_API_URL`
and `PLACEHOLDER_STOREFRONT_URL`. [docker/admin-env-subst.sh](../../docker/admin-env-subst.sh) replaces them
from `API_URL` and `STOREFRONT_URL` when the container starts. The container exits if `API_URL` is unset or
if a token is left in the bundle. `STOREFRONT_URL` is optional; it is used for the "view live" link in the
product list, for the QR code on printed labels, for "Open verify page" on the certificates page and for the
link to a published guide on the journal page.

## 4. Core helpers

Pure TypeScript with no Angular imports, under [projects/admin/src/app/core](../../projects/admin/src/app/core).

| File | What it holds |
|---|---|
| [item-types.ts](../../projects/admin/src/app/core/item-types.ts) | The item-type contract for the product form: `ItemType`, `SaleMode`, `GemGrade`; `ALLOWED_SALE_MODES`; `SECTIONS_BY_TYPE` and `sectionsFor()`; `REQUIRED_RULES`, `ALWAYS_REQUIRED` and `missingRequired()`; `quantityFieldFor()` and `derivePrice()`; category tree helpers (`flattenCategoryTree`, `ancestry`, `resolveItemType`); `buildAutoName()` and `buildAutoDescription()` |
| [permissions.ts](../../projects/admin/src/app/core/permissions.ts) | `PERMISSIONS`, the `Permission` type, `STAFF_ROLES`, `ROLE_DESCRIPTIONS`, `isStaffRole()`, the `MyPermissions` response shape |
| [labels.ts](../../projects/admin/src/app/core/labels.ts) | Helpers for the product list and printed labels: `productQrUrl()` (`<storefront>/p/<sku>`), `extractSku()` for scanned input, `inferItemType()`, `itemTypeBadge()`, `formatInr()`, `labelPrice()`, `keyWeight()`, `isLowStock()` |
| [page.ts](../../projects/admin/src/app/core/page.ts) | `Page<T>`: the shape of a Spring Data page (`content`, `totalElements`, `totalPages`, `number`, `size`) |
| [inr.ts](../../projects/admin/src/app/core/inr.ts) | Number formatting: `inr()`, `inrCompact()`, `num()`, `pct()` |
| [gst-state-codes.ts](../../projects/admin/src/app/core/gst-state-codes.ts) | `GST_STATE_CODES`, `DEFAULT_GST_STATE_CODE`, `PAN_PATTERN`, `GSTIN_PATTERN` |

## 5. How the product form adapts to item type

The form is [product-add.component.ts](../../projects/admin/src/app/pages/product-add/product-add.component.ts)
with its `.html` template. It serves `/products/new` and `/products/edit/:id`.

1. **The category decides the type.** The form loads the category tree from `GET /admin/categories` and
   flattens it. `resolveItemType()` walks from the selected category up through its parents and returns the
   first `itemType` it finds. Older categories without one fall back to their legacy `show*Fields` flags.
2. **The type decides the sections.** `syncItemType()` sets `visibleSections = sectionsFor(itemType)`. The
   template shows a block only when `has('<SECTION>')` is true. Basic information, inventory, media and
   pricing are always shown.

| Item type | Extra sections | Allowed sale modes (default first) |
|---|---|---|
| `JEWELLERY` | `JEWELLERY_DETAILS`, `PRICE_BREAKUP`, `CUSTOMIZATION` | `PER_PIECE` |
| `SET` | `JEWELLERY_DETAILS`, `PRICE_BREAKUP`, `CUSTOMIZATION` | `PER_PIECE` |
| `LOOSE_GEMSTONE` | `LOOSE_GEMSTONE_DETAILS`, `CERTIFICATION` | `PER_PIECE`, `PER_CARAT` |
| `GEMSTONE_LOT` | `LOT_DETAILS`, `CERTIFICATION` | `PER_LOT`, `PER_CARAT` |
| `ROUGH` | `ROUGH_DETAILS` | `PER_PIECE`, `PER_CARAT`, `PER_GRAM`, `PER_LOT` |
| `IDOL_CARVING` | `IDOL_DETAILS` | `PER_PIECE` |
| `STRAND_BEADS` | `STRAND_DETAILS` | `PER_STRAND`, `PER_PIECE` |
| `COMPONENT` | `COMPONENT_DETAILS` | `PER_PIECE`, `PER_GRAM`, `PER_LOT` |

3. **The type decides the sale modes.** If the current sale mode is not allowed for the new type, the form
   switches to `defaultSaleMode()`.
4. **The type decides what is required.** `applyDynamicValidators()` clears `required` from every path in
   `DYNAMIC_REQUIRED_PATHS` and re-applies the rules for the current type, so a hidden section never keeps a
   stale validator. `missingFields` lists the labels still empty and drives the summary above the Save button.
   An existing product that fails rules added after it was saved is flagged as soon as it loads.
5. **Quantity and price follow the sale mode.** `quantityFieldFor()` picks the field that carries the
   quantity (carats, grams, pieces or strands) and `derivePrice()` computes the total from the unit price.
6. **Name and description can be generated.** `buildAutoName()` and `buildAutoDescription()` compose them
   from the fields of the current type when the user changes the category.
7. **Metal-rate pricing.** For per-piece jewellery the form offers a pricing mode switch (`FIXED` or
   `METAL_RATE`). In `METAL_RATE` mode it posts the inputs to `POST /admin/products/price-preview`
   (debounced) and writes the returned price into the read-only price field. The server prices the product
   again on save.

The same rules exist on the server in
[ProductRulesService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ProductRulesService.java).
The server is the authority: a save that breaks a rule returns 400 with the missing fields in `message`.
Changing a rule means changing both files.

Quick capture ([product-quick.component.ts](../../projects/admin/src/app/pages/product-quick/product-quick.component.ts))
is the short path: photo, category and a few facts, saved as a draft through `POST /products/quick`. The
full form finishes and publishes it. Drafts and publishing are described in [store-api.md](store-api.md).

## Known gaps

- The role descriptions exist twice: `ROLE_DESCRIPTIONS` in `permissions.ts` and `StaffPermissions.describe()`
  on the server (returned by `GET /admin/staff/roles`). Nothing checks that the two texts stay the same.
- `landingPage()` in `permission.guard.ts` has no entry for `/leads`, `/social`, `/reviews`, `/returns`,
  `/orders/counter`, `/notifications`, `/staff` or `/system-maintenance`. A user who holds only those keys is
  sent to `/login`. No current role is in that position, because every staff role holds `dashboard.read`.
- The search results on the counter sale page show the main stock figure (`Product.stock`) whichever shop
  is chosen. The shop's own count appears only once the piece is on the bill.
- "Create sale" on the Inquiries page is shown only to users who hold `orders.write`. `SUPPORT` holds
  `inquiries.write` without it, so that role can read and update enquiries but not turn one into a sale.
- An enquiry's attached picture is not carried to the counter sale, and its idea text is cut to 250
  characters there, the length of an invoice description.
- The certificates page is the only check on the type and size of a certificate file; the upload endpoint
  it reuses makes none (see [store-api.md](store-api.md), Known gaps).
- The gift card list does not show how a staff-issued card was paid for, although the API returns it.
- The order pages read `channel`, `paymentReference` and `dispatchBy` with index access (`order['channel']`).
  `AdminOrder` in `order.service.ts` does not name them; they pass through its index signature.
- The Treasure closure form records a payment that staff made outside the software. It sends no payment
  date, so the API books the refund on the day the form is saved.
- Comments in several files (for example `item-types.ts`, `product-labels.component.ts`,
  `rfq-detail.component.ts` and `product-quick.component.ts`) cite `INVENTORY-CONTRACT.md`,
  `OPERATIONS-CONTRACT.md` and `GROWTH-CONTRACT.md`. Those files are not in the repository.
- Nothing in the admin calls `POST /admin/backup` any more; the "DB Backup" quick action on the dashboard and
  the "Run Backup" button on the system maintenance page were removed, with that page's invented performance
  graph and storage figures. The endpoint still exists and only records an audit log entry. The page cannot
  show whether the nightly backup on the server ran.
- The audit log page (`/logs`) covers settings changes, counter sales, review decisions, staff account
  changes, stock transfers and stock takes. Product and price edits and order-status changes are not
  recorded, and the page says so. Changes to the certificate register are recorded as well, but the page's
  note does not list them yet; journal edits and issued gift cards are not recorded. A `SYSTEM_BACKUP` line
  is a press of the removed backup button.
- The admin has no automated tests; CI only type-checks and builds it.
