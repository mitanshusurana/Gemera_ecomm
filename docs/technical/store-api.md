# Store API

The REST API behind the storefront and the admin: Spring Boot 3.2 on Java 21, PostgreSQL through
Hibernate, built with Gradle, in [projects/store-api](../../projects/store-api). Every route is under
`/api/v1`. The short overview is [projects/store-api/README.md](../../projects/store-api/README.md); the
system view is [architecture.md](architecture.md); the tables are in
[docs/database/store-db.md](../database/store-db.md).

## 1. Package guide

Code lives in `src/main/java/com/jewelry/backend`. File counts are for the current tree.

| Package | Files | What it holds |
|---|---|---|
| (root) | 1 | `BackendApplication`: enables scheduling, caching and JPA auditing |
| `controller` | 46 | REST endpoints. `Admin*` controllers and `AnalyticsController` live under `/api/v1/admin`. Some controllers (`OrderController`, `ProductController`, `RFQController`, `AppointmentController`, `ReturnController`, `TreasurePlanController`, `LoyaltyController`, `FeedController`) mix customer and staff methods |
| `service` | 45 | Business logic, one class per area (see the table below) |
| `service/notification` | 13 | `NotificationService` fans one event out to e-mail, WhatsApp and SMS; provider interfaces and implementations; two reminder jobs |
| `service/social` | 3 | The social post queue, the Meta publisher and its job |
| `service/growth` | 1 | `LeadService`: lead capture, de-duplication and the stage pipeline |
| `pricing` | 4 | Pure price arithmetic, no Spring and no I/O (section 3) |
| `security` | 7 | JWT filter and utilities, `SecurityConfig`, `StaffPermissions`, `AccessService`, `AutomationKeyFilter`, `RateLimitingFilter` |
| `config` | 5 | `DataInitializer` (admin user, category tree), `EmailTemplateSeeder`, `JournalSeeder` (the first six journal guides), `SchemaPatches`, `OpenApiConfig` |
| `entity` | 57 | JPA entities (56, one table each); `BaseEntity` supplies id and audit timestamps |
| `repository` | 52 | Spring Data JPA repositories; `AnalyticsRepository` holds the aggregate queries |
| `specification` | 1 | `ProductSpecifications`: the criteria filters for `GET /products`, including the `Visibility` enum |
| `search` | 1 | `SearchSynonyms`: static synonym groups for product search (Hindi and trade names) |
| `dto` | 92 | Request and response shapes |
| `mapper` | 1 | `EntityMapper`: entity to DTO mapping. It leaves staff-only product fields null |
| `exception` | 1 | `GlobalExceptionHandler` (section 5) |
| `util` | 7 | `AmountInWords`, `IndianMoney`, `GstStateCodes`, `PhoneNumbers`, `ClientIp`, `EmailText`, `CustomMultipartFile` |

Main services:

| Class | Area |
|---|---|
| `AuthService`, `RefreshTokenService`, `UserDetailsServiceImpl`, `UserService`, `StaffService` | Sign-in, tokens, customer profile, staff accounts |
| `ProductService`, `ProductRulesService`, `StoreService`, `ReviewService`, `CertificateService`, `JournalService` | Catalogue, item-type rules, stores, reviews and their moderation, the certificate register and its public lookup, the journal guides |
| `MetalRateService`, `MetalRateBoardService`, `MetalRateAutoLockJob` | Metal feeds, the daily rate board, the auto-lock job |
| `CartService`, `CouponService`, `GiftCardService`, `LoyaltyService`, `TreasurePlanService` | Cart totals and the things that reduce or pay them |
| `OrderService`, `ManualOrderService`, `CounterSaleService`, `OrderCompletionService`, `PaymentService`, `PaymentWebhookService` | Orders, counter sales, Razorpay orders, verification, refunds, the webhook |
| `InvoiceService`, `InvoicePdfRenderer` | GST tax invoices (order and repair service) and their PDF |
| `ReturnService`, `ExchangeService`, `RepairJobService`, `RepairJobCardRenderer`, `RFQService`, `AppointmentService`, `CustomInquiryService` | Returns, old gold exchange, repairs, quotes, appointments, inquiries |
| `StockService`, `InventoryAlertService` | Per-store stock, transfers, stock takes, low-stock and back-in-stock alerts |
| `EmailService`, `OrderNotificationService`, `RepairNotificationService`, `notification/NotificationService` | E-mail templates and the multi-channel notifier |
| `FeedService`, `FeedImageService` | Shopping feeds and JPEG copies of photos |
| `AnalyticsService` | Dashboard and analytics figures |
| `ErpSyncService` | The outbox to the ERP (see [architecture.md](architecture.md), section 4) |
| `StorageService`, `S3StorageServiceImpl` | Object storage (Cloudflare R2 through the S3 client) |

## 2. REST endpoints

The tables below were generated from the controller sources: the class-level `@RequestMapping`, each
`@GetMapping`/`@PostMapping`/`@PutMapping`/`@PatchMapping`/`@DeleteMapping`/`@RequestMapping` on a method, the
method's `@PreAuthorize`, and the URL rules in
[SecurityConfig.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/SecurityConfig.java).

How to read the "Access" column:

| Value | Meaning |
|---|---|
| public | No sign-in. Permitted by a `permitAll()` rule and no `@PreAuthorize` |
| signed in | Any authenticated caller, normally a customer. Either the `anyRequest().authenticated()` rule or `@PreAuthorize("isAuthenticated()")` |
| staff: `key` | `@PreAuthorize("@access.has('key')")`. The caller's role must hold the permission key in [StaffPermissions.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/StaffPermissions.java) |
| an expression in backticks | The `@PreAuthorize` expression as written |

The "Auto" column says "yes" when the automation role (`X-Automation-Key`) holds the required key. Paths
under `/api/v1/admin/**` additionally require a staff role or the automation role at the URL level. The
"Summary" column is the `@Operation(summary = ...)` text from the source, where one exists.

#### [AdminCategoryController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminCategoryController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/categories` | staff: `products.read` | yes | `getAllCategories` | Get all categories (including inactive) |
| POST | `/api/v1/admin/categories` | staff: `categories.write` |  | `createCategory` | Create a category |
| PUT | `/api/v1/admin/categories/{id}` | staff: `categories.write` |  | `updateCategory` | Update a category |
| DELETE | `/api/v1/admin/categories/{id}` | staff: `categories.write` |  | `deleteCategory` | Delete a category |

#### [AdminCertificateController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminCertificateController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/certificates` | staff: `products.write`, not the automation role | no | `list` | List registered certificates, newest first; search matches part of the report number |
| GET | `/api/v1/admin/certificates/{id}` | staff: `products.write`, not the automation role | no | `get` | One registered certificate |
| POST | `/api/v1/admin/certificates` | staff: `products.write`, not the automation role | no | `create` | Register a certificate (lab and report number required; 409 when the number is already registered) |
| PUT | `/api/v1/admin/certificates/{id}` | staff: `products.write`, not the automation role | no | `update` | Update a certificate (replaces every editable field) |
| DELETE | `/api/v1/admin/certificates/{id}` | staff: `products.write`, not the automation role | no | `delete` | Delete a certificate from the register |

#### [AdminController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/users` | staff: `customers.read` |  | `getAllUsers` | Get all users with CRM stats |
| GET | `/api/v1/admin/analytics/kpis` | staff: `dashboard.read` | yes | `getKpis` | Get Dashboard KPIs |
| GET | `/api/v1/admin/settings` | staff: `settings.read` |  | `getSettings` | Get Global Settings |
| PUT | `/api/v1/admin/settings` | staff: `settings.write` |  | `updateSettings` | Update Global Settings |
| GET | `/api/v1/admin/logs` | staff: `logs.read` |  | `getLogs` | Get Audit Logs |
| GET | `/api/v1/admin/health` | staff: `maintenance.write` |  | `getSystemHealth` | Get System Health |
| POST | `/api/v1/admin/backup` | staff: `maintenance.write` |  | `triggerBackup` | Trigger Database Backup |

#### [AdminCounterSaleController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminCounterSaleController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/admin/counter-sales/quote` | staff: `orders.write` |  | `quote` | Totals of a counter sale (subtotal, discount, GST, total) without saving anything |
| POST | `/api/v1/admin/counter-sales` | staff: `orders.write` |  | `create` | Record a counter sale; returns the order it created |

#### [AdminCouponController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminCouponController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/coupons` | staff: `coupons.write` |  | `list` | List every coupon, newest first |
| POST | `/api/v1/admin/coupons` | staff: `coupons.write` |  | `create` | Create a coupon (code is uppercased; 400 when it already exists) |
| PUT | `/api/v1/admin/coupons/{id}` | staff: `coupons.write` |  | `update` | Update a coupon |
| DELETE | `/api/v1/admin/coupons/{id}` | staff: `coupons.write` |  | `deactivate` | Deactivate a coupon (soft delete: the row stays for order history) |

#### [AdminExchangeController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminExchangeController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/exchange` | staff: `exchange.write` |  | `list` | List exchange requests, newest first, optionally filtered by status |
| GET | `/api/v1/admin/exchange/{id}` | staff: `exchange.write` |  | `get` | One exchange request with its event timeline and ERP sync state |
| POST | `/api/v1/admin/exchange/{id}/receive` | staff: `exchange.write` |  | `receive` | Mark the item as received at the counter or by post; e-mails the customer |
| POST | `/api/v1/admin/exchange/{id}/assay` | staff: `exchange.write` |  | `assay` | Record the assay (purity fraction, net weight, rate, deduction); computes the final value |
| POST | `/api/v1/admin/exchange/{id}/credit` | staff: `exchange.write` |  | `credit` | Issue the store-credit gift card, e-mail the code and queue the ERP purchase |
| POST | `/api/v1/admin/exchange/{id}/reject` | staff: `exchange.write` |  | `reject` | Reject the exchange with a reason; e-mails the customer |
| POST | `/api/v1/admin/exchange/{id}/cancel` | staff: `exchange.write` |  | `cancel` | Cancel an open request (customer withdrew, duplicate) |
| POST | `/api/v1/admin/exchange/{id}/erp-sync` | staff: `erp.sync` |  | `erpSync` | Send the old-gold purchase to the ERP now (credited requests only) |

#### [AdminGiftCardController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminGiftCardController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/gift-cards` | staff: `giftcards.write` |  | `list` | List gift cards, newest first |
| POST | `/api/v1/admin/gift-cards` | staff: `giftcards.write` |  | `issue` | Issue an ACTIVE gift card immediately (offline sale or goodwill) |
| POST | `/api/v1/admin/gift-cards/{id}/disable` | staff: `giftcards.write` |  | `disable` | Disable a gift card so it can no longer be redeemed |

#### [AdminInventoryController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminInventoryController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/inventory/low-stock` | staff: `stock.read` | yes | `lowStock` | Products at or below their reorder point (same list as the daily low-stock digest) |
| GET | `/api/v1/admin/inventory/incomplete` | staff: `stock.read` | yes | `incomplete` | Products that fail their item-type rules, with the missing fields as labels (ordered by name, max 2000) |
| PUT | `/api/v1/admin/inventory/erp-codes` | staff: `stock.write` |  | `mapErpCodes` | Bulk map SKUs to ERP material codes: body [{sku, erpMaterialCode}]; a blank code clears the mapping |
| PUT | `/api/v1/admin/inventory/cost-prices` | staff: `products.write` | yes | `importCostPrices` | Bulk set landed cost per unit: body [{sku, costPrice}]; a null cost clears it |

#### [AdminJournalController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminJournalController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/journal` | staff: `products.write`, not the automation role | no | `list` | List every guide, drafts included, newest first |
| POST | `/api/v1/admin/journal` | staff: `products.write`, not the automation role | no | `create` | Create a guide (400 when the slug is not valid or already exists) |
| PUT | `/api/v1/admin/journal/{id}` | staff: `products.write`, not the automation role | no | `update` | Update a guide |
| DELETE | `/api/v1/admin/journal/{id}` | staff: `products.write`, not the automation role | no | `delete` | Delete a guide for good |

#### [AdminLeadController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminLeadController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/leads` | staff: `leads.read` | yes | `list` | Search leads, newest first (stage filter, free text over name, business, city, interest, phone, e-mail) |
| GET | `/api/v1/admin/leads/summary` | staff: `leads.read` | yes | `summary` | Counts by stage, leads added in the last 7 days and follow-ups due |
| GET | `/api/v1/admin/leads/{id}` | staff: `leads.read` | yes | `get` |  |
| POST | `/api/v1/admin/leads` | staff: `leads.write` | yes | `create` | Add a lead; a lead sharing a phone, e-mail, Instagram handle or website is updated instead (duplicate=true) |
| POST | `/api/v1/admin/leads/bulk` | staff: `leads.write` | yes | `bulk` | Add up to 100 leads; each is de-duplicated like POST /admin/leads |
| PUT | `/api/v1/admin/leads/{id}` | staff: `leads.write` | yes | `update` |  |
| POST | `/api/v1/admin/leads/{id}/stage` | staff: `leads.write` | yes | `stage` | Move a lead to a stage with an optional note and follow-up date (CONTACTED sets a 3-day follow-up) |
| DELETE | `/api/v1/admin/leads/{id}` | `@access.has('leads.write') and @access.currentRole() != 'AUTOMATION'` |  | `delete` |  |

#### [AdminMetalRateController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminMetalRateController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/metal-rates/live` | staff: `rates.write` |  | `live` | Fresh fetch of the feed and FX, derived into a board (ignores any lock) |
| GET | `/api/v1/admin/metal-rates/today` | staff: `rates.write` |  | `today` | Today's board as the storefront sees it (locked or live) |
| POST | `/api/v1/admin/metal-rates/lock` | staff: `rates.write` |  | `lock` | Lock today's board: body {rates:[{metal,purity,ratePerGram}], note}; missing purities derive from the metal's 24K/999/950 line, missing metals from the live feed. Reprices METAL_RATE products. |
| POST | `/api/v1/admin/metal-rates/reprice` | staff: `rates.write` |  | `reprice` | Reprice every METAL_RATE product from today's board (locked or live) |

#### [AdminNotificationController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminNotificationController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/notifications` | staff: `logs.read` |  | `list` | Delivery log, newest first; filter by channel, status and a search on reference, event or masked recipient |
| GET | `/api/v1/admin/notifications/channels` | staff: `logs.read` or `settings.read` |  | `channels` | Which providers are configured (no secrets) |
| GET | `/api/v1/admin/notifications/events` | staff: `logs.read` or `settings.read` |  | `events` | Every event with its default and overridden WhatsApp template name and SMS text |
| POST | `/api/v1/admin/notifications/test` | staff: `settings.write` |  | `test` | Send a test message on one channel to a phone (WhatsApp, SMS) or e-mail address |

#### [AdminProductPricingController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminProductPricingController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/admin/products/price-preview` | staff: `products.write` | yes | `preview` | Price the given pricing fields against today's board without saving; 400 names the missing field |

#### [AdminRepairController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminRepairController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/repairs` | staff: `repairs.write` |  | `list` | List jobs, newest first, with optional status filter and search (job number, phone, name, email) |
| GET | `/api/v1/admin/repairs/stats` | staff: `repairs.write` |  | `stats` | Count of jobs per status, for the filter chips |
| GET | `/api/v1/admin/repairs/{id}` | staff: `repairs.write` |  | `get` | Job detail with the full event history |
| PUT | `/api/v1/admin/repairs/{id}/status` | staff: `repairs.write` |  | `updateStatus` | Move the job along the status machine; note and visibility recorded as an event |
| PUT | `/api/v1/admin/repairs/{id}/estimate` | staff: `repairs.write` |  | `setEstimate` | Set the estimate (RECEIVED moves to ASSESSED) and e-mail the customer for approval |
| PUT | `/api/v1/admin/repairs/{id}/assign` | staff: `repairs.write` |  | `assign` | Assign the job to a staff member |
| PUT | `/api/v1/admin/repairs/{id}/payment` | staff: `repairs.write` |  | `payment` | Record the final bill and payment |
| PUT | `/api/v1/admin/repairs/{id}/notes` | staff: `repairs.write` |  | `notes` | Replace the internal notes (never shown to the customer) |
| GET | `/api/v1/admin/repairs/{id}/job-card.pdf` | staff: `repairs.write` |  | `jobCard` | A5 job card PDF with a tear-off customer receipt stub |
| GET | `/api/v1/admin/repairs/{id}/invoice.pdf` | staff: `invoices.read` |  | `invoice` | Service tax invoice PDF (issued on first request once delivered or fully paid) |

#### [AdminReviewController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminReviewController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/reviews` | staff: `reviews.write` |  | `list` | List reviews, newest first, optionally filtered by status (PENDING, APPROVED, REJECTED) |
| POST | `/api/v1/admin/reviews/{id}/approve` | staff: `reviews.write` |  | `approve` | Approve a review so it shows on the product page |
| POST | `/api/v1/admin/reviews/{id}/reject` | staff: `reviews.write` |  | `reject` | Reject a review (hidden from the storefront); optional body {note} |
| DELETE | `/api/v1/admin/reviews/{id}` | staff: `reviews.write` |  | `delete` | Delete a review permanently |

#### [AdminSocialController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminSocialController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/social-posts` | staff: `social.write` | yes | `list` | List posts, newest first, optionally by status and channel |
| GET | `/api/v1/admin/social-posts/status` | staff: `social.write` | yes | `status` | Which channels can publish, whether automation posts are auto-approved, and queue counts |
| GET | `/api/v1/admin/social-posts/{id}` | staff: `social.write` | yes | `get` |  |
| POST | `/api/v1/admin/social-posts` | staff: `social.write` | yes | `create` | Queue a post (DRAFT, or APPROVED when approve=true and the caller may approve) |
| PUT | `/api/v1/admin/social-posts/{id}` | staff: `social.write` | yes | `update` |  |
| POST | `/api/v1/admin/social-posts/{id}/approve` | staff: `social.write` | yes | `approve` |  |
| POST | `/api/v1/admin/social-posts/{id}/cancel` | staff: `social.write` | yes | `cancel` |  |
| POST | `/api/v1/admin/social-posts/{id}/mark-published` | staff: `social.write` | yes | `markPublished` | Record that the post went out by hand (WhatsApp status, or a manual post) |
| DELETE | `/api/v1/admin/social-posts/{id}` | staff: `social.write` | yes | `delete` |  |

#### [AdminStaffController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminStaffController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/staff` | staff: `staff.manage` |  | `list` | List staff accounts (id, name, email, role, active) |
| GET | `/api/v1/admin/staff/roles` | staff: `staff.manage` |  | `roles` | Staff roles with a one-line scope description and their permission keys |
| POST | `/api/v1/admin/staff` | staff: `staff.manage` |  | `create` | Create a staff account: {name, email, role, password}; role must be a staff role, email unique |
| PUT | `/api/v1/admin/staff/{id}/role` | staff: `staff.manage` |  | `changeRole` | Change a staff account's role; refuses your own account and the last active ADMIN |
| PUT | `/api/v1/admin/staff/{id}/active` | staff: `staff.manage` |  | `setActive` | Activate or deactivate; refuses your own account and the last active ADMIN |
| POST | `/api/v1/admin/staff/{id}/reset-password` | staff: `staff.manage` |  | `resetPassword` | Set a new password for a staff account |

#### [AdminStockController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminStockController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/stock/summary` | staff: `stock.read` | yes | `summary` | Per location (warehouse + every store): SKUs with pieces, pieces, value at price; plus open document counts |
| GET | `/api/v1/admin/stock/products/{productId}` | staff: `stock.read` | yes | `productStock` | One product's warehouse quantity and every store counter |
| GET | `/api/v1/admin/stock/warehouse` | staff: `stock.read` | yes | `warehouseRows` | Warehouse (Product.stock) rows, paged, searched by name or SKU |
| GET | `/api/v1/admin/stock/stores/{storeId}` | staff: `stock.read` | yes | `storeRows` | One store's counter rows, paged, searched by name or SKU |
| GET | `/api/v1/admin/stock/transfers` | staff: `stock.read` | yes | `listTransfers` | Transfers newest first; optional status filter (DRAFT, IN_TRANSIT, RECEIVED, CANCELLED) |
| POST | `/api/v1/admin/stock/transfers` | staff: `stock.write` |  | `createTransfer` | Create a DRAFT transfer: {fromStoreId?, toStoreId?, note?, lines:[{productId\|sku, quantity}]} (null store = warehouse) |
| GET | `/api/v1/admin/stock/transfers/{id}` | staff: `stock.read` | yes | `getTransfer` |  |
| POST | `/api/v1/admin/stock/transfers/{id}/dispatch` | staff: `stock.write` |  | `dispatch` | DRAFT -> IN_TRANSIT; deducts every line from the source, refusing if any is short |
| POST | `/api/v1/admin/stock/transfers/{id}/receive` | staff: `stock.write` |  | `receive` | IN_TRANSIT -> RECEIVED; body {lines:[{lineId, receivedQuantity}]}, unlisted lines received in full |
| POST | `/api/v1/admin/stock/transfers/{id}/cancel` | staff: `stock.write` |  | `cancelTransfer` | Cancel a DRAFT or IN_TRANSIT transfer; an IN_TRANSIT cancel returns the pieces to the source |
| GET | `/api/v1/admin/stock/takes` | staff: `stock.read` | yes | `listTakes` | Stock takes newest first; optional status filter (OPEN, CLOSED, CANCELLED) |
| POST | `/api/v1/admin/stock/takes` | staff: `stock.write` |  | `openTake` | Open a take at {storeId?} (null = warehouse) and snapshot every product with pieces there |
| GET | `/api/v1/admin/stock/takes/{id}` | staff: `stock.read` | yes | `getTake` |  |
| POST | `/api/v1/admin/stock/takes/{id}/count` | staff: `stock.write` |  | `count` | Scan-to-count: {sku\|productId, countedQuantity (absolute) \| increment (default +1), note?} |
| GET | `/api/v1/admin/stock/takes/{id}/variance` | staff: `stock.read` | yes | `variance` | Only the counted lines whose count differs from the snapshot, with value at price |
| POST | `/api/v1/admin/stock/takes/{id}/close` | staff: `stock.write` |  | `closeTake` | Apply every counted variance to the live quantity, one AuditLog row per adjustment, then CLOSED |
| POST | `/api/v1/admin/stock/takes/{id}/cancel` | staff: `stock.write` |  | `cancelTake` |  |

#### [AdminStoreController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminStoreController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/stores` | staff: `stores.write` |  | `listStores` | List all stores |
| POST | `/api/v1/admin/stores` | staff: `stores.write` |  | `createStore` | Create a store |
| PUT | `/api/v1/admin/stores/{id}` | staff: `stores.write` |  | `updateStore` | Update a store |
| DELETE | `/api/v1/admin/stores/{id}` | staff: `stores.write` |  | `deleteStore` | Delete a store |

#### [AnalyticsController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AnalyticsController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/analytics/overview` | staff: `dashboard.read` | yes | `overview` | KPIs for the period with the previous period of the same length for comparison |
| GET | `/api/v1/admin/analytics/series` | staff: `dashboard.read` | yes | `series` | Revenue, orders and known-cost margin per day, week or month (zero-filled), plus the previous period |
| GET | `/api/v1/admin/analytics/breakdown` | staff: `dashboard.read` | yes | `breakdown` | Sales by category, metal, purity, itemType, state (place of supply) or paymentMethod |
| GET | `/api/v1/admin/analytics/products/top` | staff: `dashboard.read` | yes | `topProducts` | Best sellers by revenue or units, with known-cost margin |
| GET | `/api/v1/admin/analytics/stock` | staff: `dashboard.read` | yes | `stock` | Stock value at price and cost, dead stock (no sale in N days), low stock and per-store value |
| GET | `/api/v1/admin/analytics/export` | staff: `dashboard.read` | yes | `export` | CSV of the period's orders (report=orders) or product sales (report=products) |

#### [AppointmentController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AppointmentController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/appointments` | public |  | `createAppointment` | Book an appointment (slotStart + storeId, or a plain requestedDate for older callers) |
| GET | `/api/v1/appointments/slots` | public |  | `slots` | The day's slots with remaining capacity |
| GET | `/api/v1/appointments/mine` | signed in |  | `mine` | The signed-in customer's appointments |
| POST | `/api/v1/appointments/{id}/cancel` | public |  | `cancel` | Cancel own appointment (owner by e-mail, or phone match for guests) |
| POST | `/api/v1/appointments/{id}/reschedule` | public |  | `reschedule` | Move own appointment to another slot (goes back to PENDING) |
| GET | `/api/v1/appointments` | staff: `appointments.write` |  | `list` | List appointments for a day (or range), optionally one store and one status |
| PUT | `/api/v1/appointments/{id}/status` | staff: `appointments.write` |  | `updateStatus` |  |
| PATCH | `/api/v1/appointments/{id}/status` | staff: `appointments.write` |  | `updateStatus` |  |
| PUT | `/api/v1/appointments/{id}/assign` | staff: `appointments.write` |  | `assign` |  |
| PUT | `/api/v1/appointments/{id}/reschedule` | staff: `appointments.write` |  | `rescheduleByAdmin` |  |

#### [AuthController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AuthController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/register` | public |  | `register` | Register new user |
| POST | `/api/v1/auth/login` | public |  | `login` | Authenticate user |
| POST | `/api/v1/auth/refresh` | public |  | `refresh` | Refresh JWT token |
| GET | `/api/v1/auth/me/permissions` | signed in |  | `myPermissions` | Role and permission keys of the current user |
| POST | `/api/v1/auth/logout` | public |  | `logout` | Logout user |
| POST | `/api/v1/auth/forgot-password` | public |  | `forgotPassword` | Request password reset email |
| POST | `/api/v1/auth/reset-password` | public |  | `resetPassword` | Reset password with token |

#### [CartController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/CartController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/cart` | signed in |  | `getCart` | Get current user's cart |
| POST | `/api/v1/cart/apply-treasure` | signed in |  | `applyTreasure` | Apply the caller's matured Treasure plan (a payment, like the gift card) to the cart |
| DELETE | `/api/v1/cart/treasure` | signed in |  | `removeTreasure` | Remove the applied Treasure plan from the cart |
| POST | `/api/v1/cart/apply-points` | signed in |  | `applyPoints` | Use loyalty points as a discount (capped at the balance and loyaltyMaxRedeemPct of the subtotal) |
| DELETE | `/api/v1/cart/points` | signed in |  | `removePoints` | Stop using loyalty points on the cart |
| POST | `/api/v1/cart/items` | signed in |  | `addItem` | Add item to cart |
| PUT | `/api/v1/cart/items/{itemId}` | signed in |  | `updateQuantity` | Update item quantity |
| DELETE | `/api/v1/cart/items/{itemId}` | signed in |  | `removeItem` | Remove item from cart |
| POST | `/api/v1/cart/apply-coupon` | signed in |  | `applyCoupon` | Apply discount code |
| POST | `/api/v1/cart/apply-gift-card` | signed in |  | `applyGiftCard` | Apply a gift card to the cart |
| DELETE | `/api/v1/cart/gift-card` | signed in |  | `removeGiftCard` | Remove the applied gift card from the cart |
| POST | `/api/v1/cart/options` | signed in |  | `updateOptions` | Update cart options (e.g. Gift Wrap) |

#### [CertificateController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/CertificateController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/certificates/{reportNumber}` | public |  | `verifyCertificate` | Verify certificate: Certificate table first, then a product's lab report number |
| GET | `/api/v1/certificates/{reportNumber}/download` | public |  | `downloadCertificate` | Download the registered certificate's PDF as stored, or a one-page summary of the record when no PDF is stored |

#### [CustomInquiryController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/CustomInquiryController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/inquiries` | public |  | `createInquiry` |  |
| GET | `/api/v1/inquiries` | staff: `inquiries.write` |  | `getAllInquiries` |  |
| PATCH | `/api/v1/inquiries/{id}/status` | staff: `inquiries.write` |  | `updateStatus` |  |

#### [EmailController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/EmailController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/email/send` | staff: `emails.write` |  | `sendEmail` | Send email notification |
| POST | `/api/v1/email/subscribe` | public |  | `subscribe` | Subscribe to newsletter |
| POST | `/api/v1/email/unsubscribe` | signed in |  | `unsubscribe` | Unsubscribe from newsletter |

#### [ExchangeController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ExchangeController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/exchange/quote` | public |  | `quote` | Live estimate for old gold or silver: rate, purity fraction, deduction and value in INR |
| POST | `/api/v1/exchange/requests` | public |  | `create` | Place an exchange request (guest with name/phone/email, or signed in) |
| GET | `/api/v1/exchange/requests/mine` | signed in |  | `mine` | The signed-in customer's exchange requests, newest first |
| POST | `/api/v1/exchange/requests/{id}/cancel` | signed in |  | `cancel` | Cancel one of your own requests while it is still REQUESTED |
| GET | `/api/v1/exchange/requests/track/{requestNumber}` | public |  | `track` | Public lookup by request number and the phone it was placed with |

#### [FeedController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/FeedController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/feeds/google.xml` | public |  | `google` | Google Merchant Center feed (RSS 2.0 with the g: namespace) |
| GET | `/api/v1/feeds/facebook.csv` | public |  | `facebook` | Meta catalogue feed for Instagram, Facebook and WhatsApp (CSV) |
| GET | `/api/v1/feeds/products.csv` | public |  | `products` | Plain product list (CSV) |
| GET | `/api/v1/feeds/image/{productId}/{index}.jpg` | public |  | `image` | A feed product's photo as JPEG |
| GET | `/api/v1/admin/feeds/status` | staff: `products.read` | yes | `status` | How many products are in the feeds, which are not and why, and the feed URLs |

#### [GiftCardController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/GiftCardController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/gift-cards/purchase` | public |  | `purchase` | Start a gift card purchase: creates a PENDING_PAYMENT card and a Razorpay order |
| POST | `/api/v1/gift-cards/{giftCardId}/confirm` | public |  | `confirm` | Confirm the Razorpay payment and activate the gift card (idempotent) |
| GET | `/api/v1/gift-cards/{code}/balance` | public |  | `balance` | Check a gift card's balance by code (code is returned masked) |

#### [JournalController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/JournalController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/journal` | public |  | `list` | List the published guides, newest first (no body) |
| GET | `/api/v1/journal/{slug}` | public |  | `get` | One published guide with its body (404 when there is none or it is a draft) |

#### [LoyaltyController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/LoyaltyController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/loyalty/me` | signed in |  | `me` | The caller's balance, tier, expiring points, referral code and history page |
| GET | `/api/v1/admin/customers/{id}/loyalty` | staff: `customers.read` |  | `customerLoyalty` | A customer's loyalty summary and ledger (Admin) |
| POST | `/api/v1/admin/customers/{id}/loyalty/adjust` | staff: `customers.write` |  | `adjust` | Add or remove points with a note (Admin); body { points, note } |

#### [MetalPriceController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/MetalPriceController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/metal-prices/today` | public |  | `today` | Today's rate board (IST): the locked board when one exists, otherwise the live derivation |
| GET | `/api/v1/metal-prices/history` | public |  | `history` | Locked rates for one metal and purity over the last N days (default 30, max 366) |

#### [NotificationPreferenceController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/NotificationPreferenceController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/users/me/notification-preferences` | signed in |  | `get` | Effective notification preferences of the signed-in user |
| PUT | `/api/v1/users/me/notification-preferences` | signed in |  | `update` | Update notification preferences; a phone, when given, is stored on the profile in E.164 |

#### [OrderController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/OrderController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/orders` | signed in |  | `createOrder` | Create new order |
| GET | `/api/v1/orders` | signed in |  | `getOrders` | Get user orders (staff with orders.read see all) |
| GET | `/api/v1/orders/stats` | staff: `orders.read` | yes | `getStats` | Order counts per status for the admin list chips - Admin only |
| GET | `/api/v1/orders/{orderId}` | signed in |  | `getOrder` | Get order details - user can only see own orders |
| GET | `/api/v1/orders/{orderId}/invoice` | signed in |  | `downloadInvoice` | Download the GST tax invoice PDF - owner or Admin |
| POST | `/api/v1/orders/{orderId}/payment-order` | signed in |  | `paymentOrder` | Create or reuse the Razorpay order for a PENDING_PAYMENT order of mine |
| POST | `/api/v1/orders/{id}/erp-sync` | staff: `erp.sync` |  | `erpSync` | Send the order's sale / credit note to the ERP now - Admin only |
| GET | `/api/v1/orders/track/{id}` | signed in |  | `trackOrder` | Track order |
| PUT | `/api/v1/orders/{id}/status` | staff: `orders.write` |  | `updateStatus` | Update order status - Admin only |
| PUT | `/api/v1/orders/{id}/ship` | staff: `orders.write` |  | `ship` | Record tracking details and mark the order shipped in one call - Admin only |
| PUT | `/api/v1/orders/{id}/tracking` | staff: `orders.write` |  | `updateTracking` | Update order tracking number - Admin only |
| PUT | `/api/v1/orders/{id}/notes` | staff: `orders.write` |  | `updateNotes` | Update internal notes - Admin only |

#### [PaymentController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/PaymentController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/payments/webhook` | public |  | `razorpayWebhook` | Razorpay webhook: payment.captured / order.paid complete orders and gift cards; payment.failed is logged |
| POST | `/api/v1/payments/razorpay-order` | signed in |  | `createRazorpayOrder` | Create Razorpay Order ID |
| POST | `/api/v1/transactions/failure` | signed in |  | `logTransactionFailure` | Log failed transaction |
| POST | `/api/v1/payments/verify` | signed in |  | `verifyPayment` | Verify Payment |

#### [ProductController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ProductController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/products` | public |  | `getAllProducts` | Get paginated products |
| GET | `/api/v1/products/sku/{sku}` | public |  | `getProductBySku` | Get product by SKU (label QR codes and the admin scanner); case-insensitive, 404 when unknown |
| GET | `/api/v1/products/facets` | public |  | `getFacets` | Distinct filter values (categories, metals, stones, gem grades, crafts, sale modes, price range) across the catalogue |
| GET | `/api/v1/products/delivery-availability` | public |  | `checkDelivery` | Check delivery availability |
| GET | `/api/v1/products/{id}` | public |  | `getProductById` | Get product details |
| POST | `/api/v1/products/{id}/view` | signed in |  | `logProductView` | Log product view for recommendations |
| GET | `/api/v1/products/{id}/similar` | public |  | `getSimilarProducts` | Get similar products |
| GET | `/api/v1/products/categories` | public |  | `getCategories` | Get all categories |
| GET | `/api/v1/products/search` | public |  | `searchProducts` | Search products |
| POST | `/api/v1/products` | staff: `products.write` | yes | `createProduct` | Create product (Admin) |
| POST | `/api/v1/products/quick` | staff: `products.write` | yes | `quickCreate` | Quick capture: create a draft from a category, photos and whatever else is known |
| POST | `/api/v1/products/{id}/publish` | staff: `products.write` | yes | `publish` | Publish a draft; 400 lists the fields its item type still needs |
| POST | `/api/v1/products/{id}/unpublish` | staff: `products.write` | yes | `unpublish` | Take a product off the storefront without deleting it |
| PUT | `/api/v1/products/{id}` | staff: `products.write` | yes | `updateProduct` | Update product (Admin) |
| DELETE | `/api/v1/products/{id}` | staff: `products.write` | yes | `deleteProduct` | Delete product (Admin) |
| POST | `/api/v1/products/upload-image` | staff: `products.write` | yes | `uploadImage` | Upload image to Cloudflare R2 |
| POST | `/api/v1/products/upload-video` | staff: `products.write` | yes | `uploadVideo` | Upload video and strip audio asynchronously |

#### [RFQController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/RFQController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/rfq/requests` | staff: `rfq.write` |  | `getAllRequests` | List all RFQs, newest first, optionally filtered by status (Admin Only) |
| POST | `/api/v1/rfq/requests` | signed in |  | `createRequest` | Create RFQ |
| GET | `/api/v1/rfq/requests/{id}` | signed in |  | `getRequest` | Get RFQ details |
| GET | `/api/v1/rfq/requests/user/{userId}` | signed in |  | `getUserRequests` | Get User Requests |
| POST | `/api/v1/rfq/requests/{id}/cancel` | signed in |  | `cancelRequest` | Cancel RFQ |
| POST | `/api/v1/rfq/requests/{id}/quote` | staff: `rfq.write` |  | `createQuote` | Push Formal Quote (Admin Only) |
| GET | `/api/v1/rfq/requests/{id}/quotes` | signed in |  | `getAllQuotes` | Get All Quotes for RFQ |
| POST | `/api/v1/rfq/requests/{id}/accept` | signed in |  | `acceptQuote` | Accept the latest quote: creates the PENDING_PAYMENT order and its Razorpay order |
| POST | `/api/v1/rfq/requests/{id}/reject` | signed in |  | `rejectQuote` | Reject Quote |
| POST | `/api/v1/rfq/requests/{id}/negotiate` | signed in |  | `negotiate` | Request Negotiation |

#### [RepairController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/RepairController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/repairs/requests` | public |  | `create` | Book a repair or service job (signed in or guest with name, phone and email) |
| GET | `/api/v1/repairs/mine` | signed in |  | `mine` | The signed-in customer's repair jobs, newest first |
| GET | `/api/v1/repairs/track/{jobNumber}` | public |  | `track` | Track a job by number and phone (public); the signed-in owner needs no phone |
| POST | `/api/v1/repairs/{jobNumber}/approve-estimate` | public |  | `approveEstimate` | Customer approves the estimate: ASSESSED to APPROVED |
| POST | `/api/v1/repairs/{jobNumber}/payments/order` | public |  | `createPaymentOrder` | Create (or reuse) the Razorpay order for the amount due on an approved job |
| POST | `/api/v1/repairs/{jobNumber}/payments/verify` | public |  | `verifyPayment` | Verify the Razorpay signature from the checkout handler and record the payment |
| GET | `/api/v1/repairs/{jobNumber}/invoice` | public |  | `invoice` | Download the GST tax invoice for the service (owner, or job number + phone) |
| POST | `/api/v1/repairs/photos` | public |  | `uploadPhoto` | Upload a photo for a repair request; returns its URL |

#### [ReturnController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ReturnController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/orders/{orderId}/returns/eligibility` | signed in |  | `eligibility` | What can still be returned on one of my orders |
| POST | `/api/v1/orders/{orderId}/returns` | signed in |  | `create` | Raise a return or exchange request on one of my orders |
| GET | `/api/v1/returns/mine` | signed in |  | `mine` | My return requests, newest first |
| POST | `/api/v1/returns/{rma}/cancel` | signed in |  | `cancel` | Withdraw my return request while it is REQUESTED or APPROVED |
| GET | `/api/v1/admin/returns` | staff: `orders.write` |  | `list` | List return requests with status filter and search |
| GET | `/api/v1/admin/returns/stats` | staff: `orders.write` |  | `stats` |  |
| GET | `/api/v1/admin/returns/{id}` | staff: `orders.write` |  | `get` |  |
| PUT | `/api/v1/admin/returns/{id}/approve` | staff: `orders.write` |  | `approve` |  |
| PUT | `/api/v1/admin/returns/{id}/reject` | staff: `orders.write` |  | `reject` |  |
| PUT | `/api/v1/admin/returns/{id}/receive` | staff: `orders.write` |  | `receive` |  |
| PUT | `/api/v1/admin/returns/{id}/resolve` | staff: `orders.write` |  | `resolve` |  |

#### [ReviewController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ReviewController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/reviews` | signed in |  | `submitReview` | Submit a review |
| GET | `/api/v1/reviews/product/{productId}` | public |  | `getProductReviews` | Get reviews for a product |

#### [SettingController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/SettingController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/settings` | public |  | `getPublicSettings` | Get public settings (contact details, currency rates, home.* content, policy texts, grievance officer) and `onlinePayments`: `"true"` when live gateway keys are set, otherwise `"false"` |

#### [SitemapController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/SitemapController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/sitemap.xml` | public |  | `getSitemap` |  |

#### [StockNotificationController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/StockNotificationController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| POST | `/api/v1/notifications/stock` | public |  | `subscribeToStock` |  |

#### [StoreController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/StoreController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/stores` | public |  | `getStores` | Get all store locations |

#### [TreasurePlanController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/TreasurePlanController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/treasure/config` | public |  | `getConfig` | Get plan configuration |
| GET | `/api/v1/treasure/account` | signed in |  | `getAccount` | Get the caller's plan |
| GET | `/api/v1/treasure/accounts/{id}/redeemable` | signed in |  | `redeemable` | Gold rate protection: max(balance incl. bonus, grams x today's 24K rate); own account, or any with treasure.write |
| POST | `/api/v1/treasure/enroll` | signed in |  | `enroll` | Enroll in a new plan |
| GET | `/api/v1/treasure/account/installments` | signed in |  | `listInstallments` | The caller's installment history, newest first |
| POST | `/api/v1/treasure/account/installments/order` | signed in |  | `createInstallmentOrder` | Start this month's installment: a PENDING installment plus a Razorpay order (returns the existing pending one when there is one) |
| POST | `/api/v1/treasure/account/installments/{id}/confirm` | signed in |  | `confirmInstallment` | Confirm the Razorpay payment for an installment and apply it to the plan (idempotent) |
| GET | `/api/v1/treasure/accounts` | staff: `treasure.write` |  | `getAllAccounts` | Get all plans (Admin) |
| POST | `/api/v1/treasure/accounts/{id}/payment` | staff: `treasure.write` |  | `recordPayment` | Record a cash installment (Admin); optional body { note } |
| POST | `/api/v1/treasure/accounts/{id}/skip` | staff: `treasure.write` |  | `skipMonth` | Skip Month (Admin) |
| POST | `/api/v1/treasure/accounts/{id}/close` | staff: `treasure.write` |  | `closePlan` | Close Plan (Admin) |

#### [UserController](../../projects/store-api/src/main/java/com/jewelry/backend/controller/UserController.java)

| Method | Path | Access | Auto | Handler | Summary |
|---|---|---|---|---|---|
| GET | `/api/v1/users/me` | signed in |  | `getMe` | Get current user profile |
| PUT | `/api/v1/users/profile` | signed in |  | `updateProfile` | Update user profile |
| GET | `/api/v1/users/loyalty` | signed in |  | `getLoyalty` | Get loyalty points |
| POST | `/api/v1/users/addresses` | signed in |  | `addAddress` | Add address |
| PUT | `/api/v1/users/addresses/{id}` | signed in |  | `updateAddress` | Update address |
| DELETE | `/api/v1/users/addresses/{id}` | signed in |  | `deleteAddress` | Delete address |
| POST | `/api/v1/users/change-password` | signed in |  | `changePassword` | Change password |
| GET | `/api/v1/users/wishlist` | signed in |  | `getWishlist` | Get user wishlist |
| POST | `/api/v1/users/wishlist` | signed in |  | `addToWishlist` | Add item to wishlist |
| DELETE | `/api/v1/users/wishlist/{productId}` | signed in |  | `removeFromWishlist` | Remove item from wishlist |

Totals: 262 endpoints in 46 controllers. 50 public, 60 signed in, 151 with a staff permission key, 1 with another expression. 47 are open to the automation role.

### Endpoints that branch on the caller

The table shows the declared rule. These methods apply a further rule in code:

| Endpoint | In-code rule |
|---|---|
| `GET /api/v1/orders` | A caller with `orders.read` gets every order; anyone else gets their own |
| `GET /api/v1/orders/{orderId}`, `GET /api/v1/orders/track/{id}` | Owner, or `orders.read`; otherwise 403 |
| `GET /api/v1/orders/{orderId}/invoice` | Owner, or `invoices.read` |
| `PUT /api/v1/orders/{id}/status` with status `REFUNDED` | `OrderService` also requires `orders.refund` |
| `PUT /api/v1/admin/returns/{id}/resolve` | `ReturnService` also requires `orders.refund` |
| `GET /api/v1/products`, `/products/{id}`, `/products/sku/{sku}` | Public, but drafts are returned only to staff; staff also receive internal fields, and cost price needs `products.write` |
| `GET /api/v1/rfq/requests/{id}` and the other customer RFQ methods | Owner, or `rfq.write` |
| `GET /api/v1/orders/{orderId}/returns/eligibility`, `POST .../returns` | Owner, or `orders.read` |
| `GET /api/v1/treasure/accounts/{id}/redeemable` | Owner, or `treasure.write` |
| `POST /api/v1/reviews` | The caller needs a `DELIVERED` order that holds the product, and no earlier review of it in any status |
| `GET /api/v1/reviews/product/{productId}` | Returns approved reviews only; a review with no status counts as approved |
| `GET /api/v1/certificates/{reportNumber}` and `.../download` | The certificate register first; when no certificate is registered under the number, the product whose lab report number matches. 404 only when both miss |
| `GET /api/v1/journal`, `GET /api/v1/journal/{slug}` | Published guides only; a draft answers 404, the same as a slug that does not exist |
| `PATCH /api/v1/inquiries/{id}/status` | The status must be `PENDING`, `REVIEWED`, `CONTACTED` or `CLOSED`; anything else is a 400 |
| `POST /api/v1/email/unsubscribe` | Own address, or `emails.write` |
| `POST /api/v1/payments/webhook` | No JWT; the `X-Razorpay-Signature` HMAC is verified with `RAZORPAY_WEBHOOK_SECRET` |
| Guest endpoints for repairs, exchange tracking and appointments | The job, request or booking number plus the phone number it was placed with |

`GET /api/v1/orders/track/{id}` is listed under a `permitAll()` URL rule in `SecurityConfig`, but the method
carries `@PreAuthorize("isAuthenticated()")`, so it needs a signed-in caller.

Other HTTP surfaces: `GET /actuator/health` is public and shows no component detail; other `/actuator/**`
paths and the Swagger UI (`/swagger-ui/**`, `/v3/api-docs/**`) need the `ADMIN` role.

### Counter sales

[CounterSaleService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/CounterSaleService.java)
turns a sale made in the shop into an ordinary order, so the invoice, the ERP sale, returns and reports work
as they do for a web order.

- Body ([CounterSaleRequest.java](../../projects/store-api/src/main/java/com/jewelry/backend/dto/CounterSaleRequest.java)):
  `customerName` and `customerPhone` (both required; the phone must be a 10-digit Indian mobile number),
  optional `customerEmail`, `state`, `buyerPan`, `buyerGstin` and `note`; `lines` of
  `{productId, quantity, unitPrice}` (the product's price when `unitPrice` is absent); optional `storeId`,
  the shop the pieces are taken from (absent means the main stock; an id that is not a store is refused);
  `discount` in rupees off the whole bill before tax; `paymentMode` (`CASH`, `UPI`, `CARD` or
  `BANK_TRANSFER`) and `paymentReference`; optional `inquiryId`, the custom-design enquiry the sale settles.
- A line without a `productId` is a custom piece: something made for this customer that is not in the
  catalogue. It needs a `description` (printed on the invoice; cut to 250 characters) and a `unitPrice` above
  zero, and may carry `makingDays` (0 to 180; absent or 0 means the piece is handed over now). A line with a
  `productId` ignores both fields.
- A custom piece has no product, so `ProductRulesService.taxClass` puts it in the `OTHER` class: it is taxed
  at `taxRateDefault` and the invoice line carries HSN 7113. Its order line has no SKU, no ERP material code
  and no unit cost.
- `POST /admin/counter-sales/quote` reads only the lines and the discount. It returns `subtotal`, `discount`,
  `tax`, `total`, `panRequired` and `cashAllowed`, and saves nothing.
- Tax is worked out as in the cart: the discount is spread over the lines by value and each line is taxed at
  the rate of its own class (`CartService.taxRateFor`).
- For a total of Rs 2,00,000 or more a PAN is required and `CASH` is refused.
- The order gets `channel = COUNTER`, the payment mode as `paymentMethod`, the `paymentReference`, zero
  shipping, and an address that holds only the name, phone, state and country. `user` is set only when
  `customerEmail` matches an existing account; no account is created.
- Each product row is locked. Without a `storeId`, `Product.stock` (the warehouse quantity) is reduced; a
  line that asks for more than the stock is refused, and a product with no stock figure is not checked.
- With a `storeId`, the order stores it as `Order.counterStoreId` and each line is taken from that shop's
  `product_stocks` row through `StockService.sellFromStore`, under a row lock. `Product.stock` is left alone.
  A shop that holds fewer pieces, or has no row for the product, refuses the sale and nothing is saved. The
  quote endpoint does not look at stock, so this refusal comes only on saving.
- A made-to-order line and a custom piece take no stock from either place.
- The status is `DELIVERED`, with `deliveredAt` set. When a line is made to order, or a custom piece carries
  making days, the status is `PAID` and `dispatchBy` is today plus the longest making time.
- With an `inquiryId`, `CounterSaleService.closeInquiry` sets that enquiry's status to `CLOSED` in the same
  transaction. An id that matches no enquiry is ignored and the sale stands. The order keeps no reference to
  the enquiry; only a log line names both.
- After the commit the tax invoice is issued in the same number series as web orders
  (`InvoiceService.issueAfterCommit`), which queues the ERP `SALE`. Loyalty points are earned when the order
  has a user. An audit log row of type `COUNTER_SALE` is written.
- The order is then read, moved along, returned and refunded through the ordinary order and return
  endpoints. A refund finds no Razorpay payment on it, so nothing goes through the gateway: staff hand the
  money back over the counter, the way it was paid. `OrderService.refundOnlinePayment` and
  `ReturnService.refundThroughGateway` add the amount to `Order.refundedAmount` when the order's channel is
  `COUNTER` and its payment method is one of the four counter modes. The credit note then goes to the ERP
  with that amount as `refund_paid` and with `refund_mode` (`Cash`, `UPI`, `Card` or `Bank transfer`), so
  the ERP posts the refund payment from the cash ledger for cash and from the settlement account otherwise.
- Pieces that come back go where they were taken from. For an order with a `counterStoreId`,
  `OrderService.restockOnce` (refund, cancellation, `RETURNED`) and `ReturnService.restock` (pieces received
  on a return) add them to that shop's count through `StockService.returnToStore`; otherwise they go back
  onto `Product.stock`.

### Review moderation

- `Review.status` is `PENDING`, `APPROVED` or `REJECTED`. A row with no status was written before moderation
  existed and counts as approved (`ReviewService.effectiveStatus`).
- `POST /reviews` stores the review as `PENDING`. `GET /reviews/product/{productId}` reads through
  `ReviewRepository.findPublicByProductId`, the only product query for customers.
- One review per customer and product. A second `POST /reviews` is refused with "You have already reviewed
  this product" while the earlier review is pending or approved (or has no status). When every earlier
  review of that product by the customer is `REJECTED`, `ReviewService.createReview` deletes them and saves
  the new one as `PENDING`.
- `GET /admin/reviews` takes `status` (`PENDING`, `APPROVED`, `REJECTED`, `ALL` or blank), `page` and `size`
  (at most 100). The answer ([AdminReviewDTO.java](../../projects/store-api/src/main/java/com/jewelry/backend/dto/AdminReviewDTO.java))
  carries the reviewer's display name only: no e-mail, phone or user id.
- Approve sets `moderatedAt` and clears the note. Reject takes an optional `note` of at most 255 characters,
  kept in `moderationNote` and never shown to customers. Delete removes the row.
- Each of the three writes an audit log row (`REVIEW_APPROVE`, `REVIEW_REJECT`, `REVIEW_DELETE`) that names
  the review, its rating and the product, not the customer.
- Approve and reject e-mail the customer (`ReviewService.tellCustomer`), but only when the call changes the
  status: approving a review that is already approved sends nothing. The message is built in code
  (`decisionHtml`, notification type `REVIEW_DECISION`), not from a stored template, and goes by e-mail only.
  It names the product and links to its page; the staff note is never included. A customer who switched
  e-mail off (`User.notifyEmail` is false) gets none, and a failure to send is logged and does not undo the
  decision. Deleting a review sends nothing.

### Made-to-order tracking

- `OrderItem.makingDays` is the product's making time when the piece was made to order at the time of
  purchase, otherwise null. `OrderService` (checkout), `ManualOrderService` and `CounterSaleService` set it.
  For a custom piece sold at the counter it is the `makingDays` staff typed on the line.
- `Order.dispatchBy` is the day the order should leave the workshop: the order date plus the longest making
  time of its lines, null when every line is a stocked piece. `OrderService`, `CounterSaleService` and
  `ManualOrderService` (an order made from an accepted quote, or the replacement for a return) set it.
  `ManualOrderService` also moves `estimatedDelivery` to the making time plus
  `OrderService.STANDARD_DELIVERY_DAYS`; without a made-to-order line its estimate stays 14 days.
- Both travel on `OrderDTO` (`dispatchBy`, and `makingDays` on each item) with `channel`,
  `paymentReference` and `counterStoreId`. Nothing acts on the date: there is no reminder job and no status
  change.

### Treasure plan closure

- `POST /treasure/accounts/{id}/close` takes an optional body
  ([TreasureCloseRequest.java](../../projects/store-api/src/main/java/com/jewelry/backend/dto/TreasureCloseRequest.java)):
  `refundAmount`, `refundMode` (`BANK_TRANSFER`, `UPI` or `CASH`), `refundReference`, `refundDate` and `note`.
  Without a body, or with a zero amount, the plan is closed with nothing recorded as paid back.
- A plan that is already closed is refused. So is a negative amount, an amount above
  `TreasurePlanService.refundableAmount` (installment amount times installments paid, less what was spent on
  orders; the bonus is excluded), and a positive amount without a valid mode.
- The plan becomes `CLOSED` and stores `closedAt`, `settlementAmount`, `settlementMode`,
  `settlementReference` and `settlementNote`. `nextDueDate` is cleared. The plan DTO returns these fields and
  `refundableAmount`.
- A positive amount queues an `ADVANCE_REFUND` event for the ERP with reference `TRS-<account id>-CLOSE`,
  dated `refundDate` or today (see [architecture.md](architecture.md), section 4). The API does not pay the
  customer; it records a payment staff made by bank transfer, UPI or cash.

### Gift cards and the ERP

- When a card bought on the storefront is paid, `GiftCardService` calls `ErpSyncService.enqueueGiftCardSale`
  in the same transaction. It queues an `ADVANCE` event with reference `GC-<card code>`.
- `POST /admin/gift-cards`
  ([AdminIssueGiftCardRequest.java](../../projects/store-api/src/main/java/com/jewelry/backend/dto/AdminIssueGiftCardRequest.java))
  takes `paymentMode` (`CASH`, `UPI`, `CARD`, `BANK_TRANSFER`, or `FREE` for a card the shop gives away) and
  `paymentReference` (at most 100 characters). Both are stored on the card and `GiftCardDTO` returns
  `paymentMode`. Any other mode is a 400. The Admin form always sends a mode; the API itself accepts a
  request without one and stores none.
- A staff-issued card with one of the four money modes is queued as an `ADVANCE` when it is issued, like a
  bought card. The payload's mode is `Cash`, `UPI`, `Card` or `Bank transfer`, with the reference, and its
  customer is the person the card was made out to (`recipientName`, `recipientEmail`): the issue form takes
  no other detail of who paid. A `FREE` card, a staff-issued card with no mode, and cards for old gold or
  for a return are not queued (`ErpSyncService.giftCardWasPaidFor`).
- An order paid with a gift card reports no "Gift card" payment to the ERP. The sale payload carries one of
  three blocks: `gift_card_applied` for a card that was paid for (bought online, or issued by staff against
  a counter payment) or for return store credit; `gift_card_given` (`amount`, `reference`) for a staff-issued
  `FREE` card; `exchange_credit` for an old-gold card. A staff-issued card with no payment mode, which is
  every such card issued before the form asked, sends no block. The table in
  [architecture.md](architecture.md), section 4, lists each block and its posting.

### Certificate register

[CertificateService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/CertificateService.java)
keeps the `certificates` table and answers the public lookup behind the storefront's verify page.

- The admin endpoints read and write
  [CertificateDTO.java](../../projects/store-api/src/main/java/com/jewelry/backend/dto/CertificateDTO.java).
  The lab and the report number are required, each at most 100 characters. The report number may not
  contain `/`, `\`, `?`, `#` or `%`, because it becomes part of the lookup address. A number that is already
  registered, ignoring case, is refused with 409.
- `dateIssued` must be an ISO date (`2024-03-31`), `carat` above zero, and the other text fields at most 255
  characters. `PUT` replaces every editable field: a value the request leaves out is cleared.
- A certificate may be linked to a product by `productSku` (it wins; an unknown SKU is a 400) or by
  `productId`. `Certificate.productId` is a plain id, not a relation, so deleting the product does not fail
  and a link whose product is gone is ignored.
- There is no upload endpoint for certificates. The Admin sends the file to `POST /products/upload-image`
  (the same permission) and passes the returned address as `fileUrl`, which must be an `http` or `https`
  address ending in `.pdf`, `.jpg`, `.jpeg`, `.png` or `.webp`. The server sets `imageUrl` itself: the same
  address when the file is a picture, nothing when it is a PDF.
- Create, update and delete each write an audit log row (`CERTIFICATE_CREATE`, `CERTIFICATE_UPDATE`,
  `CERTIFICATE_DELETE`) that names the lab and the report number.
- `GET /admin/certificates` is paged (`page`, `size` up to 200), newest first; `search` matches any part of
  the report number, ignoring case.
- `GET /certificates/{reportNumber}` trims the number and looks in the register first, ignoring case. When no
  certificate is registered it falls back to the product whose `labReportNumber` matches and builds the
  answer from that product (`CertificateService.fromProduct`). A registered certificate carries `productId`,
  which the verify page uses for "View product", only when its linked product still exists and is not a
  draft.
- `GET /certificates/{reportNumber}/download` serves the stored file when the certificate is registered, its
  `fileUrl` ends in `.pdf` and lies under the file store's public address (`R2_PUBLIC_URL`), and the file
  read back is a PDF of at most 20 MB. In every other case (a picture was uploaded, nothing was uploaded,
  the file cannot be read, or only a product carries the number) it returns a one-page PDF that lists the
  details on record and says that it is the shop's own record, not the laboratory's document.

### Journal guides

The storefront's buying guides are rows of `journal_articles`
([JournalArticle.java](../../projects/store-api/src/main/java/com/jewelry/backend/entity/JournalArticle.java)),
served and edited through
[JournalService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/JournalService.java).

- Fields: `slug` (unique; lower-case letters and digits in groups joined by single hyphens; at most 120
  characters), `title` (required, at most 200), `summary` (at most 500), `topic` (at most 60),
  `readingMinutes` (1 to 120; when left empty it is estimated from the body at 200 words a minute), `body`
  (required) and `published`.
- Body format: plain text. A line that starts with `## ` is a section heading. A blank line ends a
  paragraph; lines that follow each other without a blank line are one paragraph. Nothing else is
  interpreted: HTML and Markdown are shown as typed. The server stores the body trimmed, with Unix line
  endings.
- `GET /journal` lists the published guides, newest first, without their bodies. `GET /journal/{slug}`
  returns one published guide. Both are public (`SecurityConfig` permits `GET /api/v1/journal` and
  `/api/v1/journal/**`).
- The admin endpoints use `AdminJournalArticleDTO` (in
  [JournalDtos.java](../../projects/store-api/src/main/java/com/jewelry/backend/dto/JournalDtos.java)). A slug
  that is not valid or is already taken, a missing title and an empty body are each a 400. A new guide is a
  draft unless `published` is true; an update that leaves `published` out keeps the current value. Delete
  removes the row. None of these writes an audit log row.
- [JournalSeeder.java](../../projects/store-api/src/main/java/com/jewelry/backend/config/JournalSeeder.java)
  runs at every start, called from `DataInitializer`. When the table is empty it inserts the six guides that
  used to be typed into the storefront's code, as published rows. When the table holds any guide it does
  nothing, so an edited or deleted guide is not put back while at least one guide remains. A failure is
  logged, any rows already inserted are removed, and start-up continues.

### Custom-design enquiries

- `PATCH /inquiries/{id}/status` takes `{status}`. The id is the UUID every entity inherits from
  `BaseEntity`. `CustomInquiryRepository` used to be declared with a `Long` id, so this call never found its
  row; it is declared with a `UUID` now.
- The status is upper-cased and must be `PENDING`, `REVIEWED`, `CONTACTED` or `CLOSED`
  (`CustomInquiryService.STATUSES`); anything else is a 400, and an unknown id is a 404.
- A counter sale that names an enquiry in `inquiryId` closes it (see Counter sales).

## 3. Pricing engine

A product has a `pricingMode`: `FIXED` (the price is what staff typed) or `METAL_RATE` (the price is computed
from the day's metal rate). The pieces:

| Class | Role |
|---|---|
| [PricingEngine.java](../../projects/store-api/src/main/java/com/jewelry/backend/pricing/PricingEngine.java) | The arithmetic. Takes the rate as an argument |
| [PriceBreakdown.java](../../projects/store-api/src/main/java/com/jewelry/backend/pricing/PriceBreakdown.java) | The result record: each component and the final price |
| [MetalPurities.java](../../projects/store-api/src/main/java/com/jewelry/backend/pricing/MetalPurities.java) | Which metals and purities the shop quotes and the fine fraction of each (gold 24K, 22K, 18K, 14K; silver 999, 925; platinum 950) |
| [ProductPricing.java](../../projects/store-api/src/main/java/com/jewelry/backend/pricing/ProductPricing.java) | Reads a product's metal, purity and net weight and looks the rate up on a board |
| [MetalRateService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/MetalRateService.java) | Turns the spot feed and USD/INR into a fine rate in INR per gram |
| [MetalRateBoardService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/MetalRateBoardService.java) | The rate of the day: live, or locked by staff |

The formula in `PricingEngine.price`:

```
metalValue = ratePerGram x netWeightGrams x (1 + wastagePct / 100)
making     = PER_GRAM: makingChargeValue x netWeightGrams
             PERCENT:  makingChargeValue % of metalValue
             FIXED:    makingChargeValue
price      = metalValue + making + stoneValue + otherCharges, rounded to the rupee
```

Every invalid input (no rate, zero weight, wastage over 100, a negative charge, an unknown making type) is
an `IllegalArgumentException`, which the API returns as a 400.

Where the rate comes from:

1. `MetalRateService` fetches USD per troy ounce for gold, silver and platinum from the provider named by
   the `metalRateProvider` setting, and USD/INR from the FX feeds, and caches both in memory for
   `metal-rates.cache-minutes`.
2. Fine rate per gram = USD per ounce / 31.1034768 x USD/INR x (1 + duty % + premium %). Duty and premium
   are the `metalRateDutyPct` and `metalRatePremiumPct` settings. A result built from any fallback value is
   marked `indicative`.
3. `MetalRateBoardService.today()` returns the board locked for today (IST) when one exists, otherwise the
   live derivation. Each purity is the fine rate times its fraction.
4. Staff lock the board on the admin Metal rates page (`POST /admin/metal-rates/lock`), or
   `MetalRateAutoLockJob` locks it after the hour in `metalRateAutoLockHour`. It never locks an indicative
   board.
5. Locking or `POST /admin/metal-rates/reprice` calls `ProductService.repriceMetalRateProducts`, which
   reprices every `METAL_RATE` product from the board and stamps `metalRateUsed` and `pricedAt`.

A product is also priced whenever it is saved (`ProductService.priceAndCheck`). The admin form previews the
same calculation through `POST /admin/products/price-preview`
([AdminProductPricingController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminProductPricingController.java)).
The same fine rate is used for old gold quotes and for Treasure plan gram accrual.

Cart totals are separate from product pricing. `ProductRulesService.taxClass()` puts a product in a GST class
from its item type (`JEWELLERY`, `GEMSTONE` or `OTHER`). `CartService.taxRateFor()` reads that class's rate
from the `taxRateJewelry`, `taxRateGemstones` or `taxRateDefault` setting. The cart, manual orders
(`ManualOrderService`) and the invoice (`InvoiceService`) all use the same class. Shipping and gift wrap come
from the `app.cart.*` properties. Coupons, gift cards, loyalty points and a matured Treasure plan are applied
after that.

## 4. Product visibility and feeds

### Drafts and published products

- `Product.published` is a nullable Boolean. Only an explicit `false` is a draft
  (`ProductService.isDraft`); `null` (rows older than the column) and `true` are published.
- `ProductController.visibilityFor()` decides what a listing returns. A customer or anonymous caller always
  gets `Visibility.PUBLISHED`, whatever the `published` query parameter says. Staff get `ALL` by default,
  `DRAFTS` with `published=false` and the storefront's view with `published=true`.
- A single draft requested by a non-staff caller is answered 404, not 403 (`ProductController.visible()`).
- `POST /products/quick` creates a draft. Drafts get lenient rules (`ProductRulesService.applyDraftRules`):
  no price and no weight are needed yet.
- `POST /products/{id}/publish` requires at least one photo, sets `published = true` and runs the strict
  item-type rules. A failure is a 400 that names the missing fields. A draft SKU carries the placeholder
  segment `XXX`; publishing replaces it with the stone abbreviation.
- `POST /products/{id}/unpublish` hides a product without deleting it.
- Internal fields (supplier, location, internal notes, ERP material code and others) are added to the
  response only for staff, in `ProductController.withStaffFields()`. Cost price needs `products.write`.

### Feeds and sitemap

[FeedService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/FeedService.java) builds
the feeds on each request from the live catalogue; there is no export step.

| URL | Format | Reader |
|---|---|---|
| `GET /api/v1/feeds/google.xml` | RSS 2.0 with the `g:` namespace | Google Merchant Center |
| `GET /api/v1/feeds/facebook.csv` | CSV | Meta catalogue (Instagram, Facebook, WhatsApp) |
| `GET /api/v1/feeds/products.csv` | CSV | Spreadsheets and marketplaces |
| `GET /api/v1/feeds/image/{productId}/{index}.jpg` | JPEG | Meta, which does not take WebP; made on first request by `FeedImageService` |
| `GET /api/v1/admin/feeds/status` | JSON | The admin: counts and every excluded product with its reason |
| `GET /api/v1/sitemap.xml` | XML | Search engines, through the storefront's `/sitemap.xml` route ([SitemapController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/SitemapController.java)) |

The sitemap lists a fixed set of storefront pages and then the product pages. The fixed set is the home
page, `/products`, `/about`, `/contact`, `/login`, the service pages (`/builder`, `/custom-design`,
`/gold-rate`, `/gift-card`, `/treasure`, `/exchange`, `/repairs`, `/appointments`, `/stores`) and
`/journal`. After the fixed set comes one `/products?category=<slug>` entry for each category with a published
product, then one `/journal/<slug>` entry for each published guide, read from
`journal_articles` (`JournalArticleRepository.findByPublishedTrueOrderByCreatedAtDesc`), so a guide appears in
the sitemap when it is published and leaves it when it is unpublished or deleted.

A product is in the feeds when `FeedService.exclusionReason()` returns null: it is published, not flagged
`excludeFromFeeds`, and has a name, a SKU, a price above zero and at least one `https` photo. Product links
in the Google feed and the sitemap use `FRONTEND_URL`. The Meta feed builds its JPEG image links from the
address the request arrived on (`FeedController.publicBase`).

## 5. Error handling

[GlobalExceptionHandler.java](../../projects/store-api/src/main/java/com/jewelry/backend/exception/GlobalExceptionHandler.java)
is a `@ControllerAdvice` that answers with an RFC 7807 `ProblemDetail`. Most handlers also add a `message`
property; the storefront and the admin read that field.

| Exception | Status | Notes |
|---|---|---|
| `IllegalArgumentException` | 400 | Bad input. The exception text becomes `detail` and `message` |
| `MethodArgumentNotValidException` | 400 | "Validation failed" with the field errors |
| `IllegalStateException` | 503 | A dependency is not available or not configured (for example Razorpay keys, the ERP bridge) |
| `EntityNotFoundException` | 404 | |
| `AccessDeniedException` | 403 | Thrown by `@PreAuthorize` and by services that check a second permission |
| `DisabledException` | 401 | Deactivated staff account |
| `ResponseStatusException` | as thrown | |
| `DataAccessException`, `PersistenceException`, `TransactionSystemException` | 400, 409 or 500 | The message is one of a few fixed sentences chosen from the SQLSTATE; the real cause goes to the log. Optimistic lock failures are 409 |
| `NullPointerException`, `ClassCastException`, `IndexOutOfBoundsException` and similar | 500 | "Internal Server Error"; the detail is logged, not returned |
| other `RuntimeException` | 400, or 404 when the message contains "not found" | The exception message is returned |
| `HttpRequestMethodNotSupportedException` | 405 | |
| `NoResourceFoundException` | 404 | "No such endpoint" |
| any other `Exception` | 500 | |

Conventions that follow from this:

- To reject input, throw `IllegalArgumentException` with a sentence the user can read.
- To report an unconfigured or unreachable dependency, throw `IllegalStateException`.
- An unauthenticated request gets 401 from the security filter chain (not 403), so clients can tell
  "sign in" from "not allowed".
- The auth endpoints answer 429 when a rate limit is hit.

## 6. Schema changes

There is no migration tool for the store database.

- Hibernate runs with `ddl-auto=update` in every profile (`SPRING_JPA_HIBERNATE_DDL_AUTO` overrides it). At
  start-up it creates missing tables and adds missing columns from the entity classes.
- `update` never changes the type of an existing column, never drops a column and never renames one.
- [SchemaPatches.java](../../projects/store-api/src/main/java/com/jewelry/backend/config/SchemaPatches.java)
  covers one case: a `String` field that became `columnDefinition = "TEXT"`. It widens the listed
  `varchar` columns to `TEXT` once at start-up, checks the current type first, and logs instead of failing.
  To add a column to it, set `columnDefinition = "TEXT"` on the entity field and add the table and column to
  `LONG_TEXT`. The list holds six text columns of `products` and `custom_inquiries.concept`, the customer's
  description on a design enquiry.
- To add a column: add the field to the entity. Give it a default or make it nullable, because existing rows
  will hold `NULL`. `Product.published` shows the pattern: `null` is treated as the old behaviour.
  `Review.status` follows it: `null` counts as approved, because those reviews were already public.
- A rename, a type change other than varchar to text, or a new constraint on existing data needs manual SQL
  on the database.
- Reference data is seeded at start-up by `DataInitializer` (admin user, category tree),
  `EmailTemplateSeeder` (e-mail templates), both create-if-missing, and `JournalSeeder` (the six journal
  guides, only into an empty table).
- A stored e-mail template belongs to the shop, so a change to the seed text does not reach a database that
  already holds the template. `EmailTemplateSeeder.correctStoredWording` is the exception: at each start it
  replaces the sentences listed in `WORDING_CORRECTIONS` in a stored template that still contains one
  exactly, and leaves a template that staff have rewritten alone. Two are listed: `order-delivered` no
  longer says that every piece comes with a certificate (it says "We can arrange any lab certification you
  need."), and `return-approved` asks for "any certificate that came with it".

[docs/BACKEND_CONSOLIDATION.md](../BACKEND_CONSOLIDATION.md) proposes freezing this schema under Alembic.

## 7. Tests

- Tests are in `src/test/java/com/jewelry/backend`, 42 classes: unit tests for pricing, rules, services and
  utilities, a `@WebMvcTest` for admin authorisation, and two `@SpringBootTest` classes.
- They need no database and no network. The `test` profile
  ([application-test.yml](../../projects/store-api/src/test/resources/application-test.yml)) uses in-memory
  H2 in PostgreSQL mode with `ddl-auto=create-drop` and dummy values for every required variable.
- The Docker build is the test gate. [Dockerfile](../../projects/store-api/Dockerfile) runs
  `gradle test bootJar`; a failing test stops the image.
- CI runs that build for every pull request (`backend-image` in
  [pr-checks.yml](../../.github/workflows/pr-checks.yml)) and again when the image is pushed.
- To run them locally without a JDK, build the image: `docker build -t store-api projects/store-api`. With a
  JDK 21, `./gradlew test` in `projects/store-api` does the same.

## Known gaps

- No migration tool; see section 6.
- The permission key `labels.print` is defined in `StaffPermissions` but no endpoint checks it. It is used
  only by the admin route guard.
- A rejected review that the customer writes again is deleted, with its moderation note; the audit log
  keeps the `REVIEW_REJECT` line.
- The review decision e-mail is fixed text in `ReviewService.decisionHtml`. It is not one of the stored
  e-mail templates and does not go through `NotificationService`, so staff cannot reword it and it is never
  sent by WhatsApp or SMS.
- Refunding a counter sale records the amount and sends it to the ERP; it moves no money. Staff hand it back
  over the counter.
- Stock sold from a shop's count, or put back on it, by a counter sale writes no audit log row of its own;
  the `COUNTER_SALE` row does not name the shop, so only the order's `counterStoreId` says where the pieces
  came from.
- Closing a Treasure plan records the money paid back; it does not pay it.
- A gift card that staff issued with no payment mode (every such card issued before the form asked, and any
  issued through the API without one) sends no block to the ERP, so the part of the invoice it paid stays
  open there. A card that was spent, restored by a cancelled order and then spent by a different customer
  needs a manual transfer between the parties in the ERP.
- The advance for a staff-issued gift card is booked in the name the card was made out to, because the issue
  form does not ask who paid. Issuing a card writes no audit log row.
- A custom piece on a counter sale always falls in the `OTHER` tax class (`taxRateDefault`, HSN 7113). Staff
  cannot give it another rate or HSN code, and it has no cost price, so analytics counts it as unknown cost.
- A counter sale closes the enquiry named in `inquiryId` but the order stores no link to it.
- Certificate files go through `POST /products/upload-image`, which checks neither the file's type nor its
  size; only the multipart limit (50 MB) applies. The 10 MB limit and the list of types are checked by the
  Admin screen alone. A JPEG or PNG is converted to WebP with the product-photo settings (auto-level and
  enhance), which can change how a scanned report looks; a PDF is stored untouched, so PDF is the better
  upload.
- Report numbers are unique ignoring case only in `CertificateService`. The unique constraint on
  `certificates.report_number` compares exact text, so two requests at the same moment, or a row written
  outside the API, could leave two numbers that differ only in capitals; the lookup then answers the first
  it finds.
- A stored certificate PDF larger than 20 MB, or one whose address is not under `R2_PUBLIC_URL`, is not
  served; the download answers with the summary page instead and says nothing about the stored file.
- Deleting every journal guide brings the six seeded guides back at the next start, because `JournalSeeder`
  fills an empty table. Journal edits write no audit log row.
- The certificate register and the journal admin endpoints ask for `products.write` and refuse the automation
  role by name (`@access.currentRole() != 'AUTOMATION'`), as the lead delete does: certificates and published
  guides are changed by people only.
- `TreasurePlanService.sendMaturedEmail` has a `TODO(notifications)`: the plan-matured message goes out by
  e-mail only, not through `NotificationService`.
- `POST /api/v1/admin/backup` records an audit log entry (`SYSTEM_BACKUP`) and returns a message saying that
  backups are taken by the nightly job on the server; it does not dump the database. Nothing in the admin
  calls it any more.
- `POST /api/v1/products/upload-video` is described as asynchronous in its summary but runs ffmpeg inside the
  request.
- The login attempt counters and the rate-limit buckets are in memory, per process.
- `GET /api/v1/products/delivery-availability` has no courier lookup. Every valid six-digit pincode is
  accepted with a fixed estimate of `OrderService.STANDARD_DELIVERY_DAYS` days.
- `spring.security.jwt.refresh-expiration-ms` is not set in `application.yml`; `RefreshTokenService` uses its
  default of 24 hours, the same lifetime as the access token.
- Source comments cite `INVENTORY-CONTRACT.md`, `OPERATIONS-CONTRACT.md`, `GROWTH-CONTRACT.md` and
  `FINISH-CONTRACT.md`. Those files are not in the repository.
