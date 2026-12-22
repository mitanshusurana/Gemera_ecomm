# Caratloop: what the business does with this software

This page is for the owner, shop staff, and a new developer or accountant. It says what the business sells,
who uses the software, and how the main jobs run from start to finish. Every screen and file named here
exists in the code. Where a job is not finished, a "Not finished" line says so.

[modules.md](modules.md) lists each module with its screens, files and what must be set up first.

## 1. What the business sells

Caratloop is a gems and jewellery business in Jaipur, India. It is more than a gemstone dealer. The software
covers these lines of business:

- **Loose gemstones**, sold per piece or per carat, and gemstone lots (parcels of many stones sold together).
- **Finished jewellery**, plain or studded (set with stones), priced either at a fixed price or from the day's
  metal rate plus making charges (the labour cost added to the metal value).
- **Carvings and idols**, rough stone, bead strands, components and sets. These are the item types the
  catalogue knows: `JEWELLERY`, `LOOSE_GEMSTONE`, `GEMSTONE_LOT`, `ROUGH`, `IDOL_CARVING`, `STRAND_BEADS`,
  `COMPONENT`, `SET`
  ([ProductRulesService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ProductRulesService.java)).
- **Made-to-order jewellery**: a listed design that is made after payment, a stone from stock that the
  customer picks in the builder and the workshop quotes, or a design idea sent to staff.
- **Gold savings plan** ("Treasure Chest"): the customer pays monthly and spends the balance on a purchase.
- **Gift cards**, bought online or issued by staff.
- **Old-gold exchange**: the shop buys a customer's old gold or silver and pays in store credit.
- **Repairs and services**: resizing, polishing, stone resetting, plating, chain repair, engraving, cleaning.
- **Appointments** at a store, at home, or by video call.
- **Trade (B2B) quotes**: a buyer asks for a price on several pieces and pays the quoted total.

Customers are retail buyers across India and trade buyers (jewellers, designers, wholesalers, exporters).
The books, stock by weight and purity, and GST (Goods and Services Tax) are kept in the ERP (the accounting
system).

## 2. Channels the software supports

| Channel | What the software does | Where |
|---|---|---|
| Storefront (website) | Catalogue, cart, checkout, account, and every service page in section 4 | [app.routes.ts](../../projects/storefront/src/app/app.routes.ts) |
| WhatsApp enquiry | Every WhatsApp button opens a chat with a ready message that names the product, SKU (stock code), price and link, or the order number | [whatsapp-enquiry.service.ts](../../projects/storefront/src/app/services/whatsapp-enquiry.service.ts) |
| B2B quotes | Request-for-quote form at `/rfq`; staff answer in Admin, the buyer accepts and pays | [rfq-request.ts](../../projects/storefront/src/app/pages/rfq-request.ts) |
| In-store | Counter sale (billing a sale paid in the shop, including a custom piece agreed from a design enquiry), stores list, stock per store, transfers, stock takes, printed labels with a QR code, repair intake, old-gold assay, appointments, cash instalments for the savings plan | Admin, see [modules.md](modules.md) |
| Shopping feeds | Google Merchant Center feed, Meta catalogue feed (Instagram, Facebook, WhatsApp catalogue), a plain CSV, and a sitemap | [FeedController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/FeedController.java) |
| Social posts | A queue of Instagram, Facebook and WhatsApp status posts; approved Instagram and Facebook posts are published by the API | [SocialPostService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/social/SocialPostService.java) |

The help bubble on the storefront
([chat-widget.ts](../../projects/storefront/src/app/components/chat-widget.ts)) is a short form that opens the
customer's question in WhatsApp, with links to the main stones, custom design and order tracking. It is not a live
chat inside the website.

## 3. The five parts

| Part | Who uses it | Folder |
|---|---|---|
| Storefront | Customers | `projects/storefront` |
| Admin (back office) | Shop staff and the owner | `projects/admin` |
| Store API | Runs behind the storefront and the Admin | `projects/store-api` |
| ERP API | Runs behind the ERP screens; keeps the books | `projects/erp-backend` |
| ERP screens | Owner, accountant, store keeper, production manager, auditor | `projects/erp-frontend` |

The shop side (storefront, Admin, store API) and the ERP have separate logins and separate databases. The
store API sends finished sales to the ERP on its own (flow k).

## 4. People who use the software

### Customer

A customer browses without an account. An account is needed for the cart on the server, wishlist, orders,
returns, quote requests, the savings plan, loyalty points and writing a review. Repairs, appointments,
old-gold exchange, gift card purchase, custom-design enquiries and a quote request from the builder work for
guests too
([SecurityConfig.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/SecurityConfig.java)).
A customer who buys at the counter needs no account.

### Shop staff (Admin)

Roles and what each may do come from
[StaffPermissions.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/StaffPermissions.java);
the Admin mirrors them in [permissions.ts](../../projects/admin/src/app/core/permissions.ts) to hide screens
a role cannot use. The API makes the real check on every request.

| Role | May do |
|---|---|
| `ADMIN` | The owner. Everything, including changing settings and managing staff accounts. |
| `MANAGER` | Everything except changing settings and managing staff. |
| `SALES` | Orders (view and move along), counter sales, invoices, customers, quotes (RFQ), appointments, inquiries, repairs, old gold, savings plans, gift cards, labels, reviews, leads, social posts. Views products and stock. |
| `INVENTORY` | Products, the certificate register, journal guides, categories, stock, transfers, stock takes, labels, the daily metal rate. Views orders. |
| `ACCOUNTS` | Invoices, coupons, gift cards, savings plans, old gold, the daily metal rate, "Sync to ERP", audit log. Views orders, customers and settings. |
| `SUPPORT` | Appointments, inquiries, repairs, reviews. Views orders and customers. |

Two points the role descriptions on screen do not make clear:

- A refund needs two permissions together: `orders.write` (to change the order or settle the return) and
  `orders.refund`. `ACCOUNTS` holds `orders.refund` but not `orders.write`, and `SALES` holds `orders.write`
  but not `orders.refund`. As the code stands, only `ADMIN` and `MANAGER` can complete a refund.
- A counter sale needs `orders.write`, so `ADMIN`, `MANAGER` and `SALES` can record one and `ACCOUNTS`
  cannot. Approving, rejecting or deleting a review needs `reviews.write`, which `ADMIN`, `MANAGER`, `SALES`
  and `SUPPORT` hold.
- The certificate register and the journal guides have no permission of their own. Both use the
  product-editing permission (`products.write`), so `ADMIN`, `MANAGER` and `INVENTORY` can change them and
  `SALES` cannot.
- `SUPPORT` can work on design enquiries but cannot record a counter sale, so "Create sale" on an enquiry is
  for `ADMIN`, `MANAGER` and `SALES`.

The owner creates staff accounts in Admin, Staff (`/staff`). The software stops the owner from demoting or
switching off the last active `ADMIN`
([StaffService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/StaffService.java)).

### Owner, accountant and others (ERP)

The ERP has seven roles ([roles.py](../../projects/erp-backend/app/core/roles.py)):

| Role | May do |
|---|---|
| `owner` | Everything. Only an owner can change another owner. |
| `admin` | Everything an owner can, except creating an owner or changing an owner's account. |
| `accountant` | Post and edit financial documents (invoices, bills, vouchers, expenses) and move stock. Cannot cancel or reverse a posted document, lock a year, or manage users. |
| `production_manager` | Move stock (issue metal, receive finished pieces). Cannot post financial documents. |
| `store_keeper` | Move stock. Cannot post financial documents. |
| `auditor` | Read the books and the full audit trail. |
| `read_only` | Read the books. Sees only their own actions in the audit trail. |

Cancelling or reversing a posted document, rewriting opening balances, locking a year and managing users
are for `owner` and `admin` only. The Users and Settings entries in the ERP menu show only for those two
roles ([Sidebar.tsx](../../projects/erp-frontend/src/components/ui/Sidebar.tsx)).

### Automated teams

Scheduled Claude Code sessions do recurring work ([AUTOMATION.md](../AUTOMATION.md)). Four work on this
repository and open pull requests: Engineering hygiene, Marketing and SEO, Sales funnel (CRO), and the Ops
and business report. Three work inside the running shop through the store API:

| Team | What it does in the shop |
|---|---|
| Catalogue from photos | Reads draft products, writes the name, description and tags, publishes a draft when nothing required is missing |
| Post of the day | Picks one product and queues captions in Admin, Social |
| Lead scout | Adds trade buyers to Admin, Leads, each with a first message |

These three sign in with an automation key, not a staff account. The key has its own fixed role,
`AUTOMATION`: it may read orders and the dashboard, read and edit products, read stock, and manage leads and
the social queue. It cannot refund, change settings, read customer accounts, manage staff, delete a lead, or
change the certificate register or the journal guides.
The teams' prompts and schedules live in the Claude app, not in this repository.

## 5. Main business flows

Admin screens are written as "Admin, Name (`/route`)". ERP screens as "ERP, Name (`/route`)".

### (a) From photo to published listing

1. Staff open Admin, Quick add (`/products/quick`, titled "Quick capture"). They take or pick photos, choose
   the category, and type price or unit price, the main weight, stock and an internal note. The piece is
   saved as a draft. Customers cannot see a draft.
2. The item type comes from the category. It decides the SKU prefix (`JW` jewellery, `ST` loose stone, `LT`
   lot, `RG` rough, `ID` idol or carving, `SB` strand, `CP` component, `SE` set) and which fields are needed.
3. The "Catalogue from photos" team, or a staff member in Admin, Products (`/products/edit/:id`), fills in
   the name, description, purity, stones, certificate lab and report number, cost price and ERP material code.
   When the piece has a lab report, staff can also record it in Admin, Certificates (`/certificates`) with
   the report's PDF and the product's SKU, so the storefront's lookup page (`/verify-certificate`) answers
   from the register and offers the report for download.
4. For a piece priced from the metal rate, staff set pricing mode `METAL_RATE` on the product form with net
   weight, purity, wastage (extra metal charged for loss in making) and making charges (per gram, percent,
   or fixed). The form shows a price preview.
5. Each morning the rate of the day is locked in Admin, Metal rates (`/rates`), by a person or automatically
   at the hour set there. Locking reprices every metal-rate product. Price = metal value + making + stone
   value + other charges
   ([PricingEngine.java](../../projects/store-api/src/main/java/com/jewelry/backend/pricing/PricingEngine.java)).
6. Staff press Publish in Admin, Products (`/products`). The API refuses and lists what is missing if the
   item type's required fields are not filled.
7. A published piece is on the storefront at `/products` and `/products/:id`, in the sitemap, and in the
   shopping feeds when it has a price, photo, name and SKU.

Not finished: Quick add does not take purity or metal-rate pricing; those are entered on the full product
form. The "Catalogue from photos" team is a scheduled session described in [AUTOMATION.md](../AUTOMATION.md);
its instructions are not in this repository.

### (b) Customer order: cart to payment, invoice, dispatch, delivery, return

1. The customer adds pieces to the cart (`/cart`,
   [cart.ts](../../projects/storefront/src/app/pages/cart.ts)) and may apply a coupon.
2. At checkout (`/checkout`, [checkout.ts](../../projects/storefront/src/app/pages/checkout.ts)) they give
   the address, and may apply a gift card, a matured savings plan and loyalty points. For an order of
   Rs 2,00,000 or more a PAN (tax ID) is required and cash on delivery is not offered.
3. They pay through Razorpay (the payment gateway) or choose cash on delivery (COD). A gift card or savings
   plan that covers the whole total counts as the payment.
4. The order becomes `PAID` (or `CONFIRMED` for COD). Stock is reduced. If the customer closes the tab, the
   Razorpay webhook (a message from the gateway to the API) still completes the order.
5. A GST tax invoice is issued at payment, or at dispatch for COD. The number series is `WEB/` by default
   and is set in Admin, Settings. The customer downloads the PDF from `/order-confirmation` or `/account`.
6. Staff open Admin, Orders (`/orders/:id`), move the order to `PROCESSING`, then press "Confirm shipped"
   with the tracking number and courier name. The order becomes `SHIPPED`, then `DELIVERED`.
7. The customer follows the order at `/track-order` (signed in) and in `/account`.
8. Within the return window (setting `returnWindowDays`, 7 days by default) the customer raises a return at
   `/returns/new/:orderId` for returnable pieces, per line and quantity, and sees it at `/returns/mine`.
9. Staff handle it in Admin, Returns (`/returns`): approve (with an optional restocking fee) or reject, mark
   the pieces received, then resolve as a refund through Razorpay, store credit (a gift card), or an exchange
   (a gift card applied to a replacement order). Received pieces go back into stock.
10. Messages go out by e-mail, and by WhatsApp and SMS when those are set up, at each step.
11. A customer with a delivered order for a piece may rate it and write one review on its product page. The
    review waits in Admin, Reviews (`/reviews`) and shows on the storefront only after staff approve it. The
    customer gets an e-mail when the review is approved or rejected; the note staff may leave on a rejection
    is not sent. A customer whose review was rejected may write a new one; it replaces the rejected one and
    waits for approval.

Not finished: there is no courier link; staff type the tracking number by hand. The first estimated delivery
date is always seven days after the order, and the "check delivery by pincode" box on the product page tells
every valid six-digit pincode that delivery is available. A return is valued at the invoice price, not at
today's metal rate. The wording of the review decision e-mail is fixed in the code and cannot be changed in
the Admin.

```mermaid
flowchart TD
    A[Cart and checkout] --> B{Payment}
    B -->|Razorpay| C[Order PAID]
    B -->|Cash on delivery| D[Order CONFIRMED]
    C --> E[GST invoice issued]
    C --> F[Processing then shipped]
    D --> F
    F -->|COD invoice at dispatch| E
    F --> G[Delivered]
    E --> H[Sale queued for ERP]
    H --> I{ERP rechecks GST}
    I -->|Agrees| J[Sales invoice and receipt in books]
    I -->|Differs| K[Refused until fixed]
    G --> L{Return or refund}
    L -->|Yes| M[Credit note queued for ERP]
    M --> N[Credit note in books]
```

### (c) Made-to-order and custom design

There are four ways in.

Listed made-to-order piece:

1. Staff list a design as a product and tick "Made to order" on the product form, with its making time
   (15 days when left blank). The listing pictures are a design drawing and the photograph of the stone.
2. The customer sees "Made to order, ships in about N days" on the product page and buys it like any piece.
   Cash on delivery is not offered and the piece cannot be returned.
3. The order's delivery estimate is the making time plus seven days. The order also stores the day the piece
   should leave the workshop (the order date plus the longest making time on it) and the making days of each
   line. It then follows flow (b).
4. While the order is `PAID` or `PROCESSING`, Admin, Orders (`/orders`) marks it "To make, due" with that
   date. The order page (`/orders/:id`) shows the due date and the making days on each line.

Builder:

1. The customer opens `/builder` ([builder.ts](../../projects/storefront/src/app/pages/builder.ts)) and
   picks the jewellery type, then a loose stone from the shop's real stock. Sold-out stones are not offered.
   The price shown is the stone's own.
2. They choose the setting style, metal and size, and may add engraving text. These choices carry no price.
   "Not sure yet, please advise" is offered for style and size.
3. On the review step they give a name and a phone number or e-mail and press "Request a quote for this
   design". Nothing goes into the cart and nothing is paid. "Ask on WhatsApp" opens a chat with the same
   design already written out.
4. The request arrives in Admin, Inquiries (`/inquiries`) and Admin, Leads (`/leads`) like a design enquiry,
   with the stone's SKU and link. The workshop quotes the setting, metal and making.

Design enquiry:

1. The customer sends name, contact, the idea and an optional picture at `/custom-design`
   ([custom-design.ts](../../projects/storefront/src/app/pages/custom-design.ts)). The idea may be as long
   as the customer likes.
2. It appears in Admin, Inquiries (`/inquiries`) with status Pending, Reviewed, Contacted or Closed, and is
   also added to Admin, Leads (`/leads`) as a warm lead.
3. Staff contact the customer and agree the design and price outside the software.
4. When the customer pays, staff press "Create sale" on the enquiry. The counter sale (flow l) opens with
   the customer's name, phone and e-mail and the idea as the description of a custom piece. Staff enter the
   price and, when the piece is still to be made, the days it will take, then record the payment. Saving
   issues the GST invoice and closes the enquiry. A builder quote request is turned into a sale the same
   way.

Request for quote (RFQ):

1. A signed-in buyer lists pieces, quantities and target prices at `/rfq`.
2. Staff open Admin, Quotes (RFQ) (`/rfqs/:id`) and send a quoted total.
3. The buyer presses "Accept and pay" on `/rfq`. The API creates an order for the quoted total, with tax and
   shipping added by the usual rules, and opens Razorpay. When a quoted piece is made to order, the order
   gets its due date (today plus the longest making time), so Admin, Orders marks it "To make, due" once it
   is paid.
4. After payment the order, invoice and ERP sale follow flow (b).

```mermaid
flowchart TD
    L[Listed made-to-order piece] --> C[Checkout and payment]
    A[Builder: stone and design choices] --> B[Quote request]
    B --> E[Admin Inquiries and Leads]
    D[Design enquiry form] --> E
    E -. re-entered by hand .-> F[RFQ form]
    E -->|Create sale| S[Counter sale with a custom piece]
    S --> I
    F --> G[Staff send quote]
    G --> H[Buyer accepts and pays]
    H --> I[Order created]
    C --> I
    C --> M[Admin Orders: to make, due date]
    I --> J[Invoice and ERP sale]
    J -. raised by hand .-> K[Karigar job work in ERP]
```

Not finished: the builder ends in a quote request, not an order; the price of the setting is agreed with
staff outside the software. An enquiry becomes a sale only as a counter sale, for money staff have already
taken: the software sends the customer no written quote and no payment link for it, and an enquiry that
should go through the quote flow (RFQ) is still re-entered by hand. A custom piece is taxed at the default
GST rate and printed under HSN 7113. The Admin shows what is to be made and by when, but a paid
made-to-order order does not raise the karigar (craftsman) job in the ERP; the challan is raised there by
hand (ERP, Job Work, `/job-work`), because it needs the karigar and the metal weights.

### (d) Gold savings plan (Treasure Chest)

1. A signed-in customer enrols at `/treasure`
   ([treasure-chest.ts](../../projects/storefront/src/app/pages/treasure-chest.ts)) with a monthly amount
   from Rs 1,000 to Rs 1,00,000. The plan runs 11 months. One plan per customer.
2. Each month the customer pays an instalment through Razorpay on the same page. Staff can record a cash
   instalment, or skip a month, in Admin, Treasure Plans (`/treasure`).
3. Each paid instalment is also booked as grams of 24K gold at that day's rate, and sent to the ERP as an
   advance (money received before a sale).
4. A reminder goes out three days before an instalment is due.
5. After the 11th instalment the shop adds one month's amount as a bonus and the plan is `MATURED`.
6. At checkout the customer applies the matured plan. It is worth the rupee balance or the grams at today's
   rate, whichever is higher. A part can be used and the rest kept.
7. If that order is cancelled or refunded, the value returns to the plan.
8. To close a plan early, staff pay the customer back by bank transfer, UPI or cash, then press "Close plan"
   in Admin, Treasure Plans and record the amount, how it was paid, the reference and a note. The amount
   cannot be more than what the customer paid in and has not spent; the shop's bonus is not paid out. The
   screen keeps the closing date and what was paid back, and the refund is sent to the ERP (flow k). A closed
   plan takes no more payments and cannot be spent.

Not finished: the software records the money paid back on an early closure and posts it to the books, but it
does not pay it. Staff make the transfer or hand over the cash themselves.

### (e) Gift card

1. Anyone buys a card at `/gift-card` ([gift-card.ts](../../projects/storefront/src/app/pages/gift-card.ts))
   for Rs 500 to Rs 1,00,000 and pays through Razorpay.
2. On payment the card becomes active, gets a code, and is valid for 12 months. The code is e-mailed. The
   sale of the card is sent to the ERP as money received in advance from the buyer (flow k).
3. Staff can issue or disable a card in Admin, Gift Cards (`/gift-cards`). When issuing one they say how it
   was paid for: cash, UPI, card or bank transfer, or "Not paid: given by the shop". A paid card goes to the
   ERP at once as money received in advance, in the name the card is made out to. A card the shop gives
   away sends nothing until it is spent.
4. The holder checks the balance on `/gift-card` and applies the code at `/checkout`. The balance goes down;
   at zero the card is used up. A cancelled order puts the amount back.
5. Store credit from a return or an old-gold exchange is also a gift card.
6. When an order is paid with a card that was paid for (online or at the counter) or with store credit from
   a return, the ERP sets that amount off against the sale; it is not counted as new money. If the card was
   a present, the ERP first moves the credit from the buyer of the card to the buyer of the piece.
7. When an order is paid with a card the shop gave away, the ERP books that amount as an expense in the
   ledger "Gift Cards & Goodwill Given" and marks the invoice settled by it. GST on the sale is unchanged.

Not finished: a card that staff issued before the form asked how it was paid for carries no payment mode, so
the part of an invoice it pays still stays open in the ERP for the accountant to settle. A card that was
spent, restored by a cancelled order and then spent by a different customer needs a transfer between the two
customers entered by hand in the ERP.

### (f) Old-gold exchange

1. The customer gets a live quote at `/exchange`
   ([exchange.ts](../../projects/storefront/src/app/pages/exchange.ts)) by metal, purity and weight, then
   places a request. A PAN is asked for when the value is Rs 2,00,000 or more.
2. The customer brings the metal to the shop. Staff open Admin, Old gold (`/exchange`) and mark it received.
3. Staff record the assay (the tested weight and purity). The value uses today's rate less the deduction set
   in Admin, Settings (`oldGoldDeductionPct`).
4. Staff press Credit. The customer gets a gift card for the value, or staff reject the request.
5. The purchase is sent to the ERP as a reverse-charge purchase (the shop, not the seller, pays the GST).
6. When the customer later spends that gift card, the ERP sets the credit off against the sale.
7. The customer tracks the request on `/exchange` by request number and phone, or in `/account`.

### (g) Repair job

1. The customer asks for a repair at `/repairs` ([repairs.ts](../../projects/storefront/src/app/pages/repairs.ts))
   with the item, the service wanted and photos. They get a job number.
2. Staff work in Admin, Repairs (`/repairs`): mark the piece received, enter the estimate, assign the job,
   and print the job card (a PDF with a QR code).
3. The customer approves the estimate and pays online at `/repairs/track`
   ([repair-track.ts](../../projects/storefront/src/app/pages/repair-track.ts)) with job number and phone.
   Staff can instead record cash, UPI or card.
4. Staff move the job to in progress, ready, then delivered at pickup.
5. A GST service invoice is issued when the job is delivered or fully paid, and is sent to the ERP as
   service income.

### (h) Appointment

1. The customer books at `/appointments`
   ([appointments.ts](../../projects/storefront/src/app/pages/appointments.ts)) or from a product page: a
   store visit, try-at-home or video call, with a store and a time slot.
2. Slots follow five settings in Admin, Settings (slot length, opening and closing hour, bookings per slot,
   notice needed).
3. Staff open Admin, Appointments (`/appointments`), confirm, assign a consultant, reschedule, or cancel with
   a reason, then mark completed or no-show.
4. The customer cancels or reschedules from `/account`; a guest does so by phone number.
5. A reminder goes out the day before.

### (i) Stock: stores, transfers, stock takes, labels

1. The owner adds stores in Admin, Stores (`/stores`). Customers see them at `/stores`.
2. The quantity on a product is the warehouse (main) stock, the one web orders sell from, and counter sales
   too unless a shop is chosen for the sale (flow l). Each store has its own count, shown in Admin, Stock
   (`/stock`).
3. To move pieces, staff create a transfer (`/stock/transfers/new`), dispatch it, and the receiving store
   marks it received (`/stock/transfers/:id`).
4. To count a location, staff open a stock take (`/stock/takes`), scan labels with a barcode scanner or the
   phone camera (`/stock/takes/:id`), review the differences, and close it. Closing corrects the quantities.
5. Staff print labels at Admin, Products, Print labels (`/products/labels`). The QR code on a label opens the
   storefront at `/p/:sku`, which leads to the product page.

Not finished: the Admin's stock and the ERP's stock are two separate records. A web sale reduces ERP stock
only for products that carry an ERP material code. Transfers and stock takes in the Admin are not sent to
the ERP, which has its own locations and transfers (ERP, Locations & Transfers, `/locations`).

### (j) Leads and social posts

1. Leads arrive in Admin, Leads (`/leads`) from staff, from the custom-design form and the builder's quote
   request, and from the Lead scout team. A lead whose phone, e-mail or other contact detail is already on
   file is not added twice.
2. Staff press WhatsApp or E-mail on a lead. This opens their own WhatsApp or mail program with the message;
   they send it themselves. The lead moves New, Contacted, Replied, Qualified, Quoted, Won or Lost. "Do not
   contact" is permanent.
3. Posts are queued in Admin, Social (`/social`) by staff or by the Post of the day team. A person approves
   them unless "Publish automated posts without review" is ticked in Admin, Settings, Social posts (the
   `socialAutoPublish` setting; off by default).
4. Every five minutes the API publishes approved Instagram and Facebook posts. A WhatsApp status line is
   copied and posted by hand, then marked published.

Not finished: posting needs a Meta access token; without it approved posts wait.

### (k) How a web sale reaches the books, and what the accountant does

1. When an invoice is issued, the store API puts the sale in a queue
   ([ErpSyncService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ErpSyncService.java)).
   Every five minutes it sends the queue to the ERP. Five kinds of entry travel: a sale (web order, counter
   sale or repair invoice), a credit note (refund or return), an advance (a savings-plan instalment or the
   sale of a gift card), an advance refund (a savings plan closed early), and an old-gold purchase.
2. The ERP records the sale under the shop's own invoice number
   ([integrations.py](../../projects/erp-backend/app/api/v1/integrations.py)). It works out the GST again
   from the lines. If its figure differs from the shop's, it refuses the entry and writes nothing.
3. A paid sale also posts a receipt. Cash taken at the counter goes to the cash ledger; every other payment
   goes to the bank (settlement) account. The part of a sale paid with a gift card, old-gold credit or a
   savings plan is set off against the credit the customer already holds; the part paid with a gift card
   the shop gave away is booked as an expense instead (flow e). A refund posts a credit note and
   the refund payment: the one made through Razorpay, or, for a counter sale, the money handed back over the
   counter, which leaves the cash ledger when the sale was paid in cash and the bank account otherwise.
4. A product with an ERP material code also reduces ERP stock and posts cost of goods sold.
5. If an entry fails, staff with the `erp.sync` permission press "Sync to ERP" on the order in Admin, Orders
   (`/orders/:id`) or on the request in Admin, Old gold. Gift card sales, savings-plan instalments and plan
   refunds have no such button; the timer retries them.

In the ERP the accountant then:

1. Checks web and counter invoices in ERP, Sales (`/sales`), and enters trade sales there.
2. Enters supplier bills in ERP, Purchases (`/purchases`), attaching a scan of the paper bill, and running
   costs in ERP, Expenses (`/expenses`).
3. Records money in and out with ERP, Receipt (`/vouchers/receipt`) and Payment (`/vouchers/payment`). The
   refund of a counter sale is not entered here: the link posts it with the credit note.
4. Imports the bank statement and matches it in ERP, Reconciliation (`/banking`).
5. Prepares GST returns in ERP, GST (`/gst`) and GST & Compliance (`/gst/exports`): GSTR-1 (sales return),
   GSTR-3B (monthly summary), and the GSTR-2B check of supplier bills against the portal.
6. Reads the trial balance, profit and loss, balance sheet and other reports in ERP, Reports (`/reports`).
7. At year end an owner or admin locks and closes the year in ERP, Fiscal Years (`/fiscal-years`).

Not finished: the ERP does not file returns with the GST portal; it produces the files to upload. E-invoice
and e-way bill are built but switched off until a provider's credentials are set. The link works only when
both sides hold the same shared key; without it, entries stay in the queue.

### (l) Sale at the counter

1. Staff with the `orders.write` permission open Admin, Counter sale (`/orders/counter`). They scan the
   label or search by SKU or name to add each piece, and may change the quantity and the price charged. A
   piece that is not in the catalogue is added under "Or add a custom piece": a description, which is
   printed on the invoice, a price, and the days needed to make it when it is not handed over now. The
   screen can also be opened from a design enquiry (flow c), which fills in the customer and the
   description.
2. They may take a rupee discount off the whole bill. The screen shows the value of the pieces, the GST and
   the total to collect, worked out by the API with the same tax rules as the cart.
3. They enter the customer's name and mobile number. E-mail, state (when it is not the shop's own), PAN and
   GSTIN are optional. The customer needs no account. If the e-mail belongs to an account, the sale shows in
   that customer's order history and earns loyalty points.
4. They choose how the customer paid: cash, UPI, card or bank transfer, with the slip or reference. For a
   total of Rs 2,00,000 or more a PAN is required and cash is refused.
5. Saving creates an ordinary order marked as a counter sale, with no shipping, and reduces the stock. The
   order is `DELIVERED` at once. If a piece is made to order, or a custom piece has days to make, the order
   is `PAID` with a due date, as in flow (c). A custom piece takes no stock.
6. The stock that goes down is the main (warehouse) stock, or one shop's own count when the sale names a
   shop ("Pieces taken from"). Each piece on the bill shows how many the chosen place holds. A sale from a
   shop leaves the main stock alone and is refused when the shop holds fewer pieces than the sale asks for.
   If the sale is later refunded, cancelled or returned, the pieces go back onto that shop's count.
7. The GST invoice is issued in the same number series as web orders and can be downloaded from the
   confirmation. The sale reaches the ERP by flow (k); cash is banked in the cash ledger.
8. A counter sale is refunded like any order (Admin, Orders, or a return). Staff hand the money back over
   the counter the way it was paid. The software records the refund and sends it to the ERP with the credit
   note; the ERP takes it out of the cash ledger for a cash sale and out of the bank account for UPI, card
   or bank transfer.

Not finished: the search results on the counter-sale screen show the main stock figure whichever shop is
chosen; the shop's own count shows once the piece is on the bill. A custom piece is taxed at the default GST
rate and printed under HSN 7113, whatever it is. The software records the refund of a counter sale but does
not move the money: staff hand it back.
