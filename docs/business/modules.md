# Caratloop: modules

One section per business module: what it is for, where the customer meets it, where staff work on it, which
code runs it, and what the owner must supply first. Routes and file names are taken from the code.
[overview.md](overview.md) explains how the modules join into whole business flows.

How to read the tables: "Admin `/route`" is the back office (`projects/admin`) and "ERP `/route`" is the
accounting system (`projects/erp-frontend`); the two have separate logins. Settings are fields in Admin,
Settings unless another screen is named. Names in capitals are environment variables set on the server;
section 3 lists them all.

## 1. The shop: storefront, Admin and store API

### Catalogue and listings
The list of everything for sale: loose stones, lots, jewellery, carvings and idols, strands, components and sets. A piece is a draft until staff publish it; only published pieces show on the storefront. The category decides the item type, and the item type decides which details are required and the SKU (stock code) prefix.

| Row | Detail |
|---|---|
| Customer sees | `/` ([home.ts](../../projects/storefront/src/app/pages/home.ts)), `/products` ([products.ts](../../projects/storefront/src/app/pages/products.ts)), `/products/:id` ([product-detail.ts](../../projects/storefront/src/app/pages/product-detail.ts)) |
| Staff use | Admin `/products` ([product-list.component.ts](../../projects/admin/src/app/pages/product-list/product-list.component.ts)), `/products/quick` ([product-quick.component.ts](../../projects/admin/src/app/pages/product-quick/product-quick.component.ts)), `/products/new` and `/products/edit/:id` ([product-add.component.ts](../../projects/admin/src/app/pages/product-add/product-add.component.ts)), `/categories` ([categories.component.ts](../../projects/admin/src/app/pages/categories/categories.component.ts), opened from Settings) |
| Runs on | [ProductController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ProductController.java), [AdminCategoryController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminCategoryController.java), [AdminInventoryController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminInventoryController.java), rules in [ProductRulesService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ProductRulesService.java) |
| Needs before it works | Categories with an item type. Photo storage: `R2_ACCESS_KEY`, `R2_SECRET_KEY`, `R2_ENDPOINT`, `R2_BUCKET_NAME`, `R2_PUBLIC_URL`. |

Not finished: no courier lookup sits behind the "check delivery by pincode" box on the product page; every valid six-digit pincode is told delivery is available.

### Made-to-order pieces
A catalogue piece that is manufactured after the customer pays, such as a ring designed around one of the shop's stones. Staff tick "Made to order" on the product and may enter its making time (order to dispatch; 15 days when left blank). Such a piece has no stock count and is never shown as sold out. On the website it can only be paid online; it cannot be returned, and its delivery estimate is the making time plus the standard seven days. An order that holds such a piece stores the making days on the line and the day the piece should leave the workshop (order date plus the longest making time), so staff see what is to be made and by when. A made-to-order piece can also be sold at the counter (see Counter sale).

| Row | Detail |
|---|---|
| Customer sees | "Made to order" badge and "ships in about N days" on `/products` and `/products/:id`; a note in the order summary and no cash on delivery at `/checkout` |
| Staff use | The "Made to order" tick and making time on the product form, Admin `/products/new` and `/products/edit/:id`. Admin `/orders` marks the order "To make, due" with the date while it is `PAID` or `PROCESSING`; Admin `/orders/:id` shows the due date and "Made to order, N days" on each such line |
| Runs on | `madeToOrder` and `leadTimeDays` on the product; `makingDays` on the order line and `dispatchBy` on the order; rules in [ProductRulesService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ProductRulesService.java); the payment and delivery-date rule in [OrderService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/OrderService.java); the return rule in [ReturnService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ReturnService.java) |
| Needs before it works | Nothing. A design drawing and the stone's photograph as the listing pictures. |

Not finished: a paid made-to-order order does not raise the karigar (craftsman) job in the ERP; staff raise the challan there by hand (ERP `/job-work`), because it needs the karigar and the metal weights.

### Pricing and metal rates
A product has a fixed price, or is priced from the metal rate: rate per gram x net weight, plus wastage, making charges (the labour cost added to the metal value), stone value and other charges. Staff lock the rate of the day for each purity; locking reprices every metal-rate product. The public gold-rate page shows the board, a 30-day history and a calculator.

| Row | Detail |
|---|---|
| Customer sees | `/gold-rate` ([gold-rate.ts](../../projects/storefront/src/app/pages/gold-rate.ts)); price breakdown on `/products/:id` |
| Staff use | Admin `/rates` ([metal-rates.component.ts](../../projects/admin/src/app/pages/rates/metal-rates.component.ts)); pricing fields and price preview on the product form |
| Runs on | [AdminMetalRateController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminMetalRateController.java), [MetalPriceController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/MetalPriceController.java), [AdminProductPricingController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminProductPricingController.java), [PricingEngine.java](../../projects/store-api/src/main/java/com/jewelry/backend/pricing/PricingEngine.java) |
| Needs before it works | On the Metal rates screen: `metalRateProvider`, `metalRateDutyPct`, `metalRatePremiumPct`, `metalRateAutoLockHour`. `GOLDAPI_KEY` only when the provider is `GOLDAPI_IO`; the default feed needs no key. |

### Cart and checkout
The cart totals the pieces, applies a coupon, adds GST and shipping, and takes a gift card, a matured savings plan and loyalty points. Checkout collects the address and, for Rs 2,00,000 or more, the buyer's PAN (tax ID); cash on delivery is refused at that value. For an address outside India the checkout takes no payment and sends the bag to the shop's WhatsApp, because there is no courier rate for other countries; the store API also refuses cash on delivery there. The GST rate follows the product's item type: loose stones, lots and rough use `taxRateGemstones` (HSN 7103 on the invoice), jewellery and sets use `taxRateJewelry`, and everything else uses `taxRateDefault` (both HSN 7113 unless the product carries its own code).

| Row | Detail |
|---|---|
| Customer sees | `/cart` ([cart.ts](../../projects/storefront/src/app/pages/cart.ts)), `/checkout` ([checkout.ts](../../projects/storefront/src/app/pages/checkout.ts)), `/order-confirmation` ([order-confirmation.ts](../../projects/storefront/src/app/pages/order-confirmation.ts)) |
| Staff use | Admin `/coupons` ([coupon-list.component.ts](../../projects/admin/src/app/pages/coupons/coupon-list.component.ts)); tax rates in Admin `/settings` |
| Runs on | [CartController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/CartController.java), [AdminCouponController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminCouponController.java), [CartService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/CartService.java) |
| Needs before it works | `taxRateJewelry`, `taxRateGemstones`, `taxRateDefault`. Shipping fee, free-shipping threshold and gift-wrap fee come from `CART_STANDARD_SHIPPING_FEE`, `CART_SHIPPING_THRESHOLD`, `CART_GIFT_WRAP_FEE` (defaults exist). |

### Payments
Online payment goes through Razorpay (the payment gateway) for orders, gift cards, savings-plan instalments, repair jobs and accepted quotes. The gateway also calls the API directly (a webhook), so a payment completes even if the customer closes the page. Refunds go back through the same gateway. Money taken in the shop (cash, UPI, card or bank transfer) does not pass through Razorpay; staff record it on the counter sale with its reference, and hand a refund of such a sale back over the counter (see Counter sale).

The gateway counts as ready only with live keys. While the keys are missing, or are Razorpay test keys (`rzp_test_`), the checkout shows online payment as "Not available yet", offers cash on delivery where the order allows it, and otherwise sends the bag to the shop's WhatsApp. A test key takes no real money, and before 22 December 2026 a test card could mark a real order as paid. A developer's own copy can switch test keys on with `RAZORPAY_ALLOW_TEST_MODE=true`; never set that on the live server.

| Row | Detail |
|---|---|
| Customer sees | The Razorpay window, opened from `/checkout`, `/gift-card`, `/treasure`, `/repairs/track`, `/rfq` and `/account` |
| Staff use | None. Refunds are made from Admin `/orders/:id` and `/returns` |
| Runs on | [PaymentController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/PaymentController.java), [PaymentService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/PaymentService.java), [PaymentWebhookService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/PaymentWebhookService.java) |
| Needs before it works | Live keys: `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` on the API; `RAZORPAY_KEY` on the storefront; the webhook address entered on the Razorpay dashboard. |

### Orders and invoices
An order moves through fixed steps: pending payment, paid (or confirmed for cash on delivery), processing, shipped, delivered, completed, and cancelled, returned or refunded. A sale made in the shop is entered on the counter sale screen and becomes an order like any other. The Admin order list marks a counter sale "Counter" and an order with a made-to-order piece still to be made "To make, due" with the date. A GST tax invoice with HSN codes (the tax classification of goods) and CGST/SGST or IGST by the buyer's state is issued once, at payment or at dispatch for cash on delivery, and is never edited.

| Row | Detail |
|---|---|
| Customer sees | `/account` ([account.ts](../../projects/storefront/src/app/pages/account.ts)), `/track-order` ([track-order.ts](../../projects/storefront/src/app/pages/track-order.ts)), `/order-confirmation` ([order-confirmation.ts](../../projects/storefront/src/app/pages/order-confirmation.ts)) |
| Staff use | Admin `/orders` ([order-list.component.ts](../../projects/admin/src/app/pages/order-list/order-list.component.ts)), `/orders/:id` ([order-detail.component.ts](../../projects/admin/src/app/pages/order-detail/order-detail.component.ts)) |
| Runs on | [OrderController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/OrderController.java), [OrderService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/OrderService.java), [InvoiceService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/InvoiceService.java) |
| Needs before it works | `companyLegalName`, `companyGstin`, `companyPan`, `companyStateCode`, `companyAddress`, `invoiceSeriesPrefix`. |

Not finished: no courier is connected; staff type the tracking number and courier name. The first delivery estimate is always seven days after the order.

### Counter sale
A sale made in the shop and paid on the spot. Staff scan or search the pieces, may change the price charged and take a rupee discount off the bill, enter the customer's name and mobile number, and choose cash, UPI, card or bank transfer. A piece that is not in the catalogue, made for this customer, is added as a custom piece: a description, which is printed on the invoice, a price, and the days needed to make it if it is not ready. The sale is saved as an ordinary order marked as a counter sale: no shipping, stock reduced, `DELIVERED` at once, or `PAID` with a due date when a piece is made to order or a custom piece is still to be made. The customer needs no account; when the e-mail matches one, the sale shows in that customer's orders and earns loyalty points. For Rs 2,00,000 or more a PAN is required and cash is refused. The GST invoice (same number series as web orders) and the ERP entry follow as for a web order, and the ERP banks cash in the cash ledger.

| Row | Detail |
|---|---|
| Customer sees | None (the printed or downloaded GST invoice; the order in `/account` when the e-mail matches an account) |
| Staff use | Admin `/orders/counter` ([counter-sale.component.ts](../../projects/admin/src/app/pages/counter-sale/counter-sale.component.ts)), menu entry "Counter sale", or "Create sale" on an enquiry in Admin `/inquiries`; afterwards the order is in Admin `/orders` with a "Counter" mark |
| Runs on | [AdminCounterSaleController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminCounterSaleController.java), [CounterSaleService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/CounterSaleService.java); invoice and ERP entry as in Orders and invoices |
| Needs before it works | The `orders.write` permission (`ADMIN`, `MANAGER`, `SALES`); the invoice settings listed under Orders and invoices; an active cash account in the ERP's chart of accounts (without one, cash sales are banked in the settlement account). |

Staff choose where the pieces come from: the main stock, or one of the shops, whose own count then goes down and which gets the pieces back if the sale is refunded or returned. Each piece on the bill shows how many the chosen place holds, and a quantity above that is marked before the sale is saved. A refund of a counter sale is paid over the counter the way the sale was paid; the software records it and the ERP takes the money out of the cash ledger (cash) or the bank (UPI, card, bank transfer).

A sale opened with "Create sale" on a design enquiry arrives with the customer's name, phone and e-mail and the idea as the description of a custom piece. Recording it closes the enquiry.

Not finished: the search results on the counter-sale screen show the main stock figure whichever shop is chosen; the shop's own count shows once the piece is on the bill. A custom piece is always taxed at the default GST rate (`taxRateDefault`) and printed under HSN 7113; staff cannot choose another rate or code for it, and it has no cost price for the margin reports. The software records the refund of a counter sale but does not move the money: staff hand it back.

### Returns
A customer asks to return pieces from a delivered order within the return window. Staff approve or reject, record what came back and in what condition, then settle by refund, store credit or a replacement order. Each return has an `RMA-` number and sends a credit note to the ERP.

| Row | Detail |
|---|---|
| Customer sees | `/returns/new/:orderId` ([return-new.ts](../../projects/storefront/src/app/pages/return-new.ts)), `/returns/mine` ([returns-mine.ts](../../projects/storefront/src/app/pages/returns-mine.ts)), policy page `/returns` ([policies.ts](../../projects/storefront/src/app/pages/policies.ts)) |
| Staff use | Admin `/returns` ([return-list.component.ts](../../projects/admin/src/app/pages/returns/return-list.component.ts)) |
| Runs on | [ReturnController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ReturnController.java), [ReturnService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ReturnService.java) |
| Needs before it works | `returnWindowDays` (7 if blank); the "returnable" tick on each product; Razorpay keys for refunds. The wording of the public policy pages (returns, shipping, cancellation, warranty) and the grievance officer are typed in Admin, Settings, Policies; until then each page asks the customer to contact the shop. |

Not finished: a returned piece is valued at its invoice price, not at today's metal rate. Settling a return needs both `orders.write` and `orders.refund`, which only `ADMIN` and `MANAGER` hold together.

### Exchange (old gold)
The shop buys a customer's old gold or silver and pays in store credit. The storefront gives a live quote; staff record the assay (tested weight and purity) at the counter and credit the value as a gift card. The purchase goes to the ERP under reverse charge (the shop pays the GST because the seller is not registered).

| Row | Detail |
|---|---|
| Customer sees | `/exchange` ([exchange.ts](../../projects/storefront/src/app/pages/exchange.ts)); a block in `/account` ([account-exchange.ts](../../projects/storefront/src/app/components/account-exchange.ts)) |
| Staff use | Admin `/exchange` ([exchange-list.component.ts](../../projects/admin/src/app/pages/exchange/exchange-list.component.ts)) |
| Runs on | [ExchangeController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ExchangeController.java), [AdminExchangeController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminExchangeController.java), [ExchangeService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ExchangeService.java) |
| Needs before it works | `oldGoldDeductionPct`, `silverRatePerGram`; the metal rate; the ERP link for the purchase entry. |

### Repairs
Repair and service jobs such as resizing, polishing, stone resetting, plating and engraving. Each job has a number, an estimate the customer approves, a printable job card and a GST service invoice. The customer tracks and pays online with the job number and phone.

| Row | Detail |
|---|---|
| Customer sees | `/repairs` ([repairs.ts](../../projects/storefront/src/app/pages/repairs.ts)), `/repairs/track` and `/repairs/track/:jobNumber` ([repair-track.ts](../../projects/storefront/src/app/pages/repair-track.ts)); a block in `/account` ([account-repairs.ts](../../projects/storefront/src/app/components/account-repairs.ts)) |
| Staff use | Admin `/repairs` ([repair-list.component.ts](../../projects/admin/src/app/pages/repairs/repair-list.component.ts)) |
| Runs on | [RepairController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/RepairController.java), [AdminRepairController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminRepairController.java), [RepairJobService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/RepairJobService.java) |
| Needs before it works | `serviceInvoiceSeriesPrefix`, `repairServiceSac` (the service tax code), `taxRateRepairService`; Razorpay keys for online payment. |

### Appointments
Customers book a store visit, a try-at-home visit or a video call in a time slot. Staff confirm, assign a consultant, reschedule, cancel, and mark the visit completed or no-show. A reminder is sent the day before.

| Row | Detail |
|---|---|
| Customer sees | `/appointments` ([appointments.ts](../../projects/storefront/src/app/pages/appointments.ts)); booking window on `/products/:id`; a block in `/account` ([account-appointments.ts](../../projects/storefront/src/app/components/account-appointments.ts)) |
| Staff use | Admin `/appointments` ([appointment-list.component.ts](../../projects/admin/src/app/pages/appointments/appointment-list.component.ts)) |
| Runs on | [AppointmentController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AppointmentController.java), [AppointmentService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/AppointmentService.java) |
| Needs before it works | At least one store. `appointmentSlotMinutes`, `appointmentOpenHour`, `appointmentCloseHour`, `appointmentMaxPerSlot`, `appointmentLeadHours` (defaults exist). |

### Gift cards
A gift card is a balance with a code, valid for 12 months. Customers buy one for Rs 500 to Rs 1,00,000; staff can issue or disable one. When staff issue a card the form asks how it was paid for: cash, UPI, card or bank transfer (the last three with a reference), or "Not paid: given by the shop". Store credit from a return or an old-gold exchange is also a gift card. When a card is paid for, online or at the counter, its sale goes to the ERP as money received in advance: from the buyer of an online card, and in the name the card was made out to for a card issued by staff. When an order is paid with such a card or with return store credit, the ERP sets that amount off against the sale (moving the credit from the card's holder to the buyer of the piece when they differ); an old-gold card is set off as exchange credit. A card the shop gave away brings in no money: when it is spent, the ERP books the amount as an expense under "Gift Cards & Goodwill Given" and marks the invoice settled by it.

| Row | Detail |
|---|---|
| Customer sees | `/gift-card` ([gift-card.ts](../../projects/storefront/src/app/pages/gift-card.ts)); "Have a gift card?" at `/checkout` |
| Staff use | Admin `/gift-cards` ([gift-card-list.component.ts](../../projects/admin/src/app/pages/gift-cards/gift-card-list.component.ts)) |
| Runs on | [GiftCardController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/GiftCardController.java), [AdminGiftCardController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminGiftCardController.java), [GiftCardService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/GiftCardService.java) |
| Needs before it works | Razorpay keys for purchase; e-mail (`MAIL_*`) to deliver the code; the ERP link for the entries in the books. |

Not finished: a card that staff issued before the form asked how it was paid for carries no payment mode, so the part of an invoice it pays still stays open in the ERP for the accountant. The form does not ask who paid for a card issued at the counter; the ERP books the money in the name the card was made out to. A card that was spent, restored by a cancelled order and then spent by a different customer needs a transfer between the two customers entered by hand in the ERP.

### Treasure Chest savings plan
A gold savings plan: the customer pays a fixed amount for 11 months and the shop adds one month as a bonus. Each instalment is also counted as grams of 24K gold at that day's rate. A matured plan is spent at checkout at the rupee balance or the gram value, whichever is higher. When staff close a plan early they record what was paid back to the customer: the amount, bank transfer, UPI or cash, the reference and a note. The amount cannot be more than what the customer paid in and has not spent, and the bonus is not paid out. The plan keeps the closing date and these details, and the refund goes to the ERP.

| Row | Detail |
|---|---|
| Customer sees | `/treasure` ([treasure-chest.ts](../../projects/storefront/src/app/pages/treasure-chest.ts)); "apply plan" at `/checkout` |
| Staff use | Admin `/treasure` ([treasure-plan-list.component.ts](../../projects/admin/src/app/pages/treasure-plans/treasure-plan-list.component.ts)): record a cash instalment, skip a month, close a plan with the amount paid back |
| Runs on | [TreasurePlanController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/TreasurePlanController.java), [TreasurePlanService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/TreasurePlanService.java) |
| Needs before it works | Razorpay keys; the metal rate; the ERP link so instalments post as advances and a closure refund posts against them. |

Not finished: the software records the money paid back on an early closure and sends it to the ERP, but it does not pay it; staff make the bank transfer or UPI payment, or hand over the cash, themselves.

### Loyalty
Customers earn points on paid orders and spend them at checkout as a discount before tax. Points expire, are reversed when an order is cancelled or refunded, and can be adjusted by staff with a note. Tiers come from lifetime points (Silver, Gold from 2,000, Platinum from 10,000); a referral code gives a bonus to both people on the new customer's first paid order.

| Row | Detail |
|---|---|
| Customer sees | Rewards block in `/account` ([account.ts](../../projects/storefront/src/app/pages/account.ts)); points at `/checkout`; referral code when registering at `/login` ([login.ts](../../projects/storefront/src/app/pages/login.ts)) |
| Staff use | Admin `/customers` ([customer-list.component.ts](../../projects/admin/src/app/pages/customers/customer-list.component.ts)) to view and adjust points; Rewards section of Admin `/settings` |
| Runs on | [LoyaltyController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/LoyaltyController.java), [LoyaltyService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/LoyaltyService.java) |
| Needs before it works | `loyaltyPointsPer100`, `loyaltyPointValue`, `loyaltyMaxRedeemPct`, `loyaltyExpiryMonths`, `loyaltyReferralBonus` (defaults exist). |

### Wishlist and compare
A signed-in customer saves pieces to a wishlist kept on their account. Compare puts chosen pieces side by side; it lives in the browser only and is not saved.

| Row | Detail |
|---|---|
| Customer sees | `/wishlist` ([wishlist.ts](../../projects/storefront/src/app/pages/wishlist.ts)), `/compare` ([compare.ts](../../projects/storefront/src/app/pages/compare.ts)) |
| Staff use | None |
| Runs on | [UserController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/UserController.java) for the wishlist; [compare.service.ts](../../projects/storefront/src/app/services/compare.service.ts) for compare |
| Needs before it works | Nothing extra |

### Reviews
A customer with a delivered order for a piece can rate it and write one review. A new review is pending and hidden. Staff approve it, reject it with an optional note for staff, or delete it; only approved reviews show on the product page. When a review is approved or rejected the customer gets one e-mail saying so, with a link to the product page; the staff note is never sent, and a customer who has switched e-mail off gets none. Reviews written before moderation existed count as approved. Each staff action is written to the audit log.

| Row | Detail |
|---|---|
| Customer sees | Review list and form on `/products/:id` ([product-detail.ts](../../projects/storefront/src/app/pages/product-detail.ts)); after sending, a message that the review will appear once it has been approved; an e-mail when staff approve or reject it |
| Staff use | Admin `/reviews` ([review-list.component.ts](../../projects/admin/src/app/pages/reviews/review-list.component.ts)): filter by status, approve, reject, delete. The screen shows the reviewer's name only, no contact details |
| Runs on | [ReviewController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ReviewController.java), [AdminReviewController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminReviewController.java), [ReviewService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ReviewService.java) |
| Needs before it works | The `reviews.write` permission for the staff who moderate (`ADMIN`, `MANAGER`, `SALES`, `SUPPORT`); e-mail (`MAIL_*`) for the decision message. |

A customer whose review was rejected may write a new one, which replaces it and waits for approval.

Not finished: the wording of the two decision e-mails is fixed in the code; staff cannot change it in the Admin, and the message goes by e-mail only, not by WhatsApp or SMS. A customer whose review is deleted is not told.

### B2B quotes (RFQ)
A request for quote lets a buyer ask for a price on several pieces at once, with quantities and target prices. Staff answer with a quoted total. Accepting it creates an order for that total and opens payment. When a quoted piece is made to order, the order gets the same due date as a made-to-order order from the website.

| Row | Detail |
|---|---|
| Customer sees | `/rfq` ([rfq-request.ts](../../projects/storefront/src/app/pages/rfq-request.ts)) |
| Staff use | Admin `/rfqs` ([rfq-list.component.ts](../../projects/admin/src/app/pages/rfq-list/rfq-list.component.ts)), `/rfqs/:id` ([rfq-detail.component.ts](../../projects/admin/src/app/pages/rfq-detail/rfq-detail.component.ts)) |
| Runs on | [RFQController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/RFQController.java), [RFQService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/RFQService.java), [ManualOrderService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ManualOrderService.java) |
| Needs before it works | A customer account (the buyer must sign in); Razorpay keys. |

### Custom design and builder
Two ways to ask for something made for the customer. Both end as an enquiry for staff; neither takes a payment on the website. Once the design and the price are agreed, staff press "Create sale" on the enquiry: the counter sale opens with the customer and the idea filled in as a custom piece, and recording the sale closes the enquiry (see Counter sale). The builder has four steps: jewellery type, a loose stone from the shop's real stock, design choices (setting style, metal, size, engraving), and a review. "Request a quote for this design" sends the choices with the stone's SKU and link to staff; "Ask on WhatsApp" opens a chat with the same design written out. Only the stone has a price; the workshop quotes the setting, metal and making. The design form sends an idea, as long as the customer likes, and a picture to staff.

| Row | Detail |
|---|---|
| Customer sees | `/builder` ([builder.ts](../../projects/storefront/src/app/pages/builder.ts)), `/custom-design` ([custom-design.ts](../../projects/storefront/src/app/pages/custom-design.ts)) |
| Staff use | Admin `/inquiries` ([inquiry-list.component.ts](../../projects/admin/src/app/pages/inquiries/inquiry-list.component.ts)): set the status (Pending, Reviewed, Contacted, Closed) and "Create sale"; each enquiry, from the form or the builder, is also added to Admin `/leads` |
| Runs on | [CustomInquiryController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/CustomInquiryController.java), [CustomInquiryService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/CustomInquiryService.java); the sale through [CounterSaleService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/CounterSaleService.java); the builder reads the catalogue and the categories through [ProductController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ProductController.java) and keeps its option lists in [builder.service.ts](../../projects/storefront/src/app/services/builder.service.ts) |
| Needs before it works | Published, in-stock products in a category whose item type is `LOOSE_GEMSTONE` for the builder's stone step; the WhatsApp enquiry number for "Ask on WhatsApp"; photo storage (`R2_*`) for the picture attached to the design form. |

Until the fix of December 2026, changing the status of an enquiry never worked: the software looked the enquiry up by the wrong kind of id and never found it. Only the four statuses above are accepted.

Not finished: the builder does not create an order; the quote is agreed with staff outside the software. The builder looks for stones in the newest 1,000 published products only. An enquiry becomes a sale only as a counter sale, for money staff have already taken: the software sends the customer no written quote and no payment link for it. "Create sale" needs the counter-sale permission (`orders.write`), which `SUPPORT` does not hold although it can see the button. The order does not record which enquiry it came from.

### Journal (buying guides)
Short guides for buyers of gemstones. Staff write them in the Admin: a title, the address word (slug), a topic, a reading time, a summary and the text. A guide is a draft until it is published; only published guides show on the storefront and in the sitemap. The text is plain: a line that starts with `## ` is a heading and a blank line separates paragraphs. The shop starts with six guides: how weight is quoted, how to judge an emerald, ruby and sapphire treatments, choosing a yellow sapphire, what a lab report tells you, and caring for gemstone jewellery. Guides give general gemmology only: no prices, no claims about the shop's stock, and no promise that a stone is certified.

| Row | Detail |
|---|---|
| Customer sees | `/journal` ([journal.ts](../../projects/storefront/src/app/pages/journal.ts)), `/journal/:slug` ([journal-article.ts](../../projects/storefront/src/app/pages/journal-article.ts)); "Journal" link in the footer |
| Staff use | Admin `/journal` ([journal-list.component.ts](../../projects/admin/src/app/pages/journal/journal-list.component.ts)), menu entry "Journal": write, edit, publish or unpublish, delete |
| Runs on | [JournalController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/JournalController.java), [AdminJournalController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminJournalController.java), [JournalService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/JournalService.java); the six starting guides come from [JournalSeeder.java](../../projects/store-api/src/main/java/com/jewelry/backend/config/JournalSeeder.java) |
| Needs before it works | The `products.write` permission for the staff who write (`ADMIN`, `MANAGER`, `INVENTORY`). |

Not finished: a guide holds headings and paragraphs only, with no pictures, links or lists. If every guide is deleted, the six starting guides come back the next time the store API restarts; unpublish a guide to hide it and keep the text. Edits to guides are not written to the audit log. When the store API cannot be reached, the Journal pages cannot show the guides.

### Certificates and verification
A customer types a lab report number and sees the details the shop holds for that report, under the heading "Report on record". Staff keep a register of certificates in the Admin: the laboratory, the report number, the date, the stone's details, the report itself as a PDF or a picture, and the product it belongs to. The answer comes from the register first, or, when no certificate is registered under the number, from the product that carries that report number. "Download PDF" gives the uploaded report when it is a PDF; otherwise it gives a one-page summary that says it is the shop's own record and not the laboratory's document. Stone grading and certificate links also show on the product page. A piece is described as certified only when it carries a certificate; for the rest the shop's line is "We can arrange any lab certification you need."

| Row | Detail |
|---|---|
| Customer sees | `/verify-certificate` ([verify-certificate.ts](../../projects/storefront/src/app/pages/verify-certificate.ts)) |
| Staff use | Admin `/certificates` ([certificate-list.component.ts](../../projects/admin/src/app/pages/certificates/certificate-list.component.ts)), menu entry "Certificates": search by report number, add, edit, delete, upload the report, link a product by its SKU. Certificate lab, report number and image also remain on the Admin product form (`/products/edit/:id`) |
| Runs on | [CertificateController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/CertificateController.java), [AdminCertificateController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminCertificateController.java), [CertificateService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/CertificateService.java) |
| Needs before it works | A certificate in the register, or a lab report number on the product. The `products.write` permission for the staff who keep the register (`ADMIN`, `MANAGER`, `INVENTORY`). Photo storage (`R2_*`) for the report file. |

Each change to the register is written to the audit log.

Not finished: the report file goes through the same upload as product photos. Only the Admin screen checks that it is a PDF, JPEG, PNG or WebP of 10 MB or less; the server does not. A photo of a report is processed like a product photo, which can change how it looks, so a PDF is the better upload. The rule that no two report numbers differ only in capitals is kept by the software, not by the database. The verify page still calls the record a "Digital Asset" in the shop's "certificate archive", also when no certificate is registered and the answer came from a product.

### Stores and stock
Stores are the shop's physical locations. Stock is held as one warehouse quantity per product (what web orders sell from, and counter sales unless a shop is chosen) plus a count per store. Numbered transfers move pieces between places; a stock take counts a location and corrects the figures when closed.

| Row | Detail |
|---|---|
| Customer sees | `/stores` ([store-locator.ts](../../projects/storefront/src/app/pages/store-locator.ts)) |
| Staff use | Admin `/stores` ([store-list.component.ts](../../projects/admin/src/app/pages/stores/store-list.component.ts)), `/stock`, `/stock/transfers`, `/stock/transfers/new`, `/stock/transfers/:id`, `/stock/takes`, `/stock/takes/:id` ([stock.routes.ts](../../projects/admin/src/app/pages/stock/stock.routes.ts)) |
| Runs on | [StoreController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/StoreController.java), [AdminStoreController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminStoreController.java), [AdminStockController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminStockController.java), [StockService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/StockService.java) |
| Needs before it works | Stores created in Admin `/stores`. |

Not finished: Admin transfers and stock takes are not sent to the ERP, which keeps its own stock by location.

### Labels and QR
Staff print price labels for chosen products. Each label carries a QR code that opens the piece on the storefront, so a customer in the shop can scan it. The same code is scanned during a stock take.

| Row | Detail |
|---|---|
| Customer sees | `/p/:sku` ([sku-redirect.ts](../../projects/storefront/src/app/pages/sku-redirect.ts)), which leads to `/products/:id` |
| Staff use | Admin `/products/labels` ([product-labels.component.ts](../../projects/admin/src/app/pages/product-labels/product-labels.component.ts)), reached from "Print labels" on Admin `/products` |
| Runs on | [ProductController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/ProductController.java) (lookup by SKU); labels are drawn in the Admin itself |
| Needs before it works | `STOREFRONT_URL` for the Admin, so the QR code points at the right site; a SKU on each product. |

### Customers
Customer accounts: sign-up, sign-in, password reset, profile, addresses, order history. Staff see the customer list and each customer's loyalty points.

| Row | Detail |
|---|---|
| Customer sees | `/login` ([login.ts](../../projects/storefront/src/app/pages/login.ts)), `/forgot-password` ([forgot-password.ts](../../projects/storefront/src/app/pages/forgot-password.ts)), `/reset-password` ([reset-password.ts](../../projects/storefront/src/app/pages/reset-password.ts)), `/account` ([account.ts](../../projects/storefront/src/app/pages/account.ts)) |
| Staff use | Admin `/customers` ([customer-list.component.ts](../../projects/admin/src/app/pages/customers/customer-list.component.ts)) |
| Runs on | [AuthController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AuthController.java), [UserController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/UserController.java), [AdminController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminController.java) |
| Needs before it works | E-mail (`MAIL_*`) and `FRONTEND_URL` for password-reset links; `JWT_SECRET` for sign-in. |

### Staff and permissions
Staff accounts and what each role may do. The owner creates accounts, changes roles, switches accounts off and resets passwords. Changes are written to the audit log.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | Admin `/staff` ([staff-list.component.ts](../../projects/admin/src/app/pages/staff/staff-list.component.ts)), `/logs` ([audit-log.component.ts](../../projects/admin/src/app/pages/audit-logs/audit-log.component.ts)) |
| Runs on | [AdminStaffController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminStaffController.java), [StaffPermissions.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/StaffPermissions.java), [StaffService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/StaffService.java) |
| Needs before it works | `ADMIN_EMAIL` and `ADMIN_PASSWORD`, which create the first owner account when the API starts. |

### Notifications (e-mail, SMS, WhatsApp)
One service sends every customer message for orders, returns, repairs, old gold, appointments, savings-plan reminders and back-in-stock. E-mail goes by default; WhatsApp and SMS go when a provider is set up and the customer allows it. Every attempt is logged.

| Row | Detail |
|---|---|
| Customer sees | Message choices in `/account` ([account-notifications.ts](../../projects/storefront/src/app/components/account-notifications.ts)); "notify me" on a sold-out `/products/:id`; newsletter box in the footer |
| Staff use | Admin `/notifications` ([notification-list.component.ts](../../projects/admin/src/app/pages/notifications/notification-list.component.ts)) for the log, channel status and a test send; Messaging section of Admin `/settings` |
| Runs on | [NotificationService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/notification/NotificationService.java), [AdminNotificationController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminNotificationController.java), [NotificationPreferenceController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/NotificationPreferenceController.java), [StockNotificationController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/StockNotificationController.java) |
| Needs before it works | E-mail: `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`. WhatsApp: `WHATSAPP_PROVIDER`, `WHATSAPP_PHONE_NUMBER_ID`, `WHATSAPP_ACCESS_TOKEN`, and templates approved in the WhatsApp Business account. SMS: `SMS_PROVIDER`, `SMS_API_KEY`, `SMS_SENDER_ID`, `SMS_TEMPLATE_ID`. |

The "order delivered" e-mail no longer says that every piece comes with a certificate; it says "We can arrange any lab certification you need." The "return approved" e-mail asks the customer to send back "any certificate that came with it". The e-mail texts are stored in the shop's database when the API first starts; a stored text that still holds one of the two old sentences exactly is corrected at the next start, and a text that has been rewritten is left alone. The e-mail about a review decision (see Reviews) is sent directly, not through this service, and by e-mail only.

Not finished: the newsletter box stores the address, but there is no screen to write or send a newsletter.

### Leads and social (growth)
Leads is a list of possible buyers with a stage from New to Won or Lost; staff send the first message themselves from their own WhatsApp or e-mail. Social is a queue of posts for Instagram, Facebook and WhatsApp status; approved Instagram and Facebook posts are published automatically.

| Row | Detail |
|---|---|
| Customer sees | None (the `/custom-design` form and the builder's quote request add a lead) |
| Staff use | Admin `/leads` ([lead-list.component.ts](../../projects/admin/src/app/pages/leads/lead-list.component.ts)), `/social` ([social-queue.component.ts](../../projects/admin/src/app/pages/social/social-queue.component.ts)) |
| Runs on | [AdminLeadController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminLeadController.java), [AdminSocialController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminSocialController.java), [SocialPublishJob.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/social/SocialPublishJob.java) |
| Needs before it works | `META_SOCIAL_ACCESS_TOKEN` with `META_INSTAGRAM_USER_ID` and/or `META_FACEBOOK_PAGE_ID`; `API_URL`; `AUTOMATION_API_KEY` for the automated teams. "Publish automated posts without review" in Admin `/settings`, Social posts (the `socialAutoPublish` setting) is off by default: every post the automated teams add waits for a person's approval. Ticking it lets those teams approve their own posts. |

Not finished: WhatsApp status posts are copied and posted by hand.

### Product feeds and sitemap
Feeds are live lists of published products that Google Merchant Center and the Meta catalogue (Instagram and Facebook shops, WhatsApp catalogue) fetch on their own. The sitemap lists the storefront's pages for search engines: the home page, the catalogue, the service pages (builder, custom design, gold rate, gift card, savings plan, old-gold exchange, repairs, appointments, stores), the journal and each published guide, one catalogue page for each kind of stone or jewellery on sale, and the published products. A product is in the feeds when it is published and has a price, photo, name and SKU, and is not marked as excluded.

| Row | Detail |
|---|---|
| Customer sees | None directly; shoppers meet the products on Google, Instagram, Facebook and WhatsApp |
| Staff use | "Shopping feeds" panel on Admin `/products` (feed addresses and the products left out, with reasons); the "Leave out of the shopping feeds" tick on the product form, Admin `/products/new` and `/products/edit/:id`, which keeps a piece on the storefront but out of every feed |
| Runs on | [FeedController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/FeedController.java), [FeedService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/FeedService.java), [SitemapController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/SitemapController.java) |
| Needs before it works | `FRONTEND_URL` (product links in the feeds and sitemap); a Merchant Center account and a Meta catalogue pointed at the feed addresses. |

The sitemap reads the journal guides from the same list staff edit in the Admin, so a guide enters the sitemap when it is published and leaves it when it is unpublished or deleted.

### Analytics
Sales, margin, customers and stock figures for a chosen period, with a comparison to the period before: by category, item type, metal, purity, state and payment method, top products, slow and low stock, and a CSV export. Margin uses the cost price saved on each order line.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | Admin `/dashboard` ([dashboard.component.ts](../../projects/admin/src/app/pages/dashboard/dashboard.component.ts)), `/analytics` ([analytics.component.ts](../../projects/admin/src/app/pages/analytics/analytics.component.ts)) |
| Runs on | [AnalyticsController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AnalyticsController.java), [AnalyticsService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/AnalyticsService.java) |
| Needs before it works | A cost price on each product (single entry or CSV import on Admin `/products`). Orders made before cost prices were entered show as "unknown cost". |

### Settings
One screen holds the shop's contact details, tax rates, invoice details, currency rates, and the settings for repairs, old gold, rewards, appointments, returns, messaging, social posts and the home page. Contact details and home page text are read by the storefront. A second screen, System Maintenance, shows the store API's processor use, memory use and uptime, and states how backups are taken: a job on each server runs every night, and nothing in the Admin starts a backup or a restore or shows whether last night's backup succeeded ([deploy/README.md](../../deploy/README.md)).

| Row | Detail |
|---|---|
| Customer sees | Contact details, footer and home page content on `/`, `/contact` ([contact.ts](../../projects/storefront/src/app/pages/contact.ts)) and `/about` ([about.ts](../../projects/storefront/src/app/pages/about.ts)) |
| Staff use | Admin `/settings` ([settings.component.ts](../../projects/admin/src/app/pages/settings/settings.component.ts)), `/system-maintenance` ([system-maintenance.component.ts](../../projects/admin/src/app/pages/system-maintenance/system-maintenance.component.ts)) |
| Runs on | [SettingController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/SettingController.java) (public values), [AdminController.java](../../projects/store-api/src/main/java/com/jewelry/backend/controller/AdminController.java) (all values) |
| Needs before it works | Nothing extra. Only `ADMIN` can save changes. |

### ERP link (web sales into the books)
The store API sends every invoice (web order, counter sale, repair), refund, savings-plan instalment, gift card sale, early-closure refund of a savings plan and old-gold purchase to the ERP, and retries on a timer, up to 30 times, until the ERP accepts it. The ERP records a sale under the shop's own invoice number and refuses it if its own GST calculation differs. Money taken as cash goes to the ERP's cash ledger; every other payment goes to the settlement (bank) account. The refund of a counter sale, which staff hand back over the counter, leaves the same ledger the sale was banked in. What a customer pays with a gift card, old-gold credit or a savings plan is set off against credit already in the books, not banked again. A gift card staff issue against money taken at the counter is sent like one bought online. A gift card the shop gave away is the exception: no money came in for it, so the ERP books what it pays as an expense, in the ledger "Gift Cards & Goodwill Given" (`DISC-001`), which it creates the first time one is spent.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | "Sync to ERP" on Admin `/orders/:id` and Admin `/exchange`; the results appear in ERP `/sales`, `/purchases` and the vouchers. Gift card sales, instalments and closure refunds have no button and wait for the timer |
| Runs on | [ErpSyncService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ErpSyncService.java) on the shop side; [integrations.py](../../projects/erp-backend/app/api/v1/integrations.py) on the ERP side |
| Needs before it works | `ERP_BASE_URL` and `ERP_API_KEY` on the store API; the same key as `ECOMMERCE_API_KEY` on the ERP; `ECOMMERCE_SETTLEMENT_ACCOUNT_CODE`; an active cash account in the ERP's chart of accounts for cash taken at the counter; an ERP material code on each product whose sale should reduce ERP stock. |

Not finished: a gift card that staff issued before the form asked how it was paid for still leaves the part of the invoice it paid open in the ERP. A gift card that was spent, restored by a cancelled order and spent again by a different customer needs a transfer between the two customers entered by hand in the ERP.

## 2. The ERP: books, stock and tax

ERP screens are listed in the menu in [Sidebar.tsx](../../projects/erp-frontend/src/components/ui/Sidebar.tsx). Customers never see the ERP, so "Customer sees" is "None" throughout, apart from printed or e-mailed documents.

### ERP sales
Sales invoices for counter and trade sales: tax invoice, export invoice and bill of supply, with weight and purity on each line, GST on material and on making charges, and cost of goods sold. Quotes and sales orders are kept before the invoice and turn into it. Money received is recorded with a receipt voucher; a sales return with a credit note. A counter sale recorded in Admin `/orders/counter` arrives here through the ERP link like a web sale, so it is not typed in again.

| Row | Detail |
|---|---|
| Customer sees | None (the printed or e-mailed invoice) |
| Staff use | ERP `/sales` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/sales/page.tsx>)), `/orders` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/orders/page.tsx>)), `/vouchers/receipt` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/vouchers/receipt/page.tsx>)), `/vouchers/credit-note` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/vouchers/credit-note/page.tsx>)) |
| Runs on | [sales.py](../../projects/erp-backend/app/api/v1/sales.py), [orders.py](../../projects/erp-backend/app/api/v1/orders.py), [vouchers.py](../../projects/erp-backend/app/api/v1/vouchers.py), [mail.py](../../projects/erp-backend/app/api/v1/mail.py) |
| Needs before it works | Company details and GSTIN in ERP `/settings`; parties; stock items; an active fiscal year. `SMTP_*` to e-mail an invoice. |

### ERP purchases
Supplier bills with weight and purity, input tax credit (GST paid on purchases that reduces GST owed), reverse charge on old gold bought from unregistered sellers, and TDS sections. A wrong bill is amended by reversing and re-posting it, never by deleting. Purchase orders are kept in Quotes & Orders; payments use a payment voucher and returns a debit note. A scan of the supplier's paper bill (PDF, JPEG, PNG or WebP, up to 5 MB) can be attached to a bill. The file is stored in the ERP's database, and "View scan" opens it from the register, the bill form and the bill view. Only users of the same company can open it.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/purchases` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/purchases/page.tsx>)), `/orders` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/orders/page.tsx>)), `/vouchers/payment` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/vouchers/payment/page.tsx>)), `/vouchers/debit-note` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/vouchers/debit-note/page.tsx>)) |
| Runs on | [purchases.py](../../projects/erp-backend/app/api/v1/purchases.py), [attachments.py](../../projects/erp-backend/app/api/v1/attachments.py), [orders.py](../../projects/erp-backend/app/api/v1/orders.py), [vouchers.py](../../projects/erp-backend/app/api/v1/vouchers.py) |
| Needs before it works | Supplier parties; stock items; bank and cash accounts. |

A scan is uploaded as soon as it is chosen, so a scan that is replaced, or chosen for a bill that is never saved, belongs to no bill. Each new upload clears such files out once they are more than 24 hours old. A scan that any bill points at is never removed.

Not finished: a bill form left open for more than 24 hours after its scan was chosen can be saved pointing at a scan that was already cleared; "View scan" on that bill then says the scan is no longer on file. A bill saved before scans were stored shows no scan, because no file was ever kept for it.

### ERP expenses
Running costs such as rent, electricity and courier, paid from cash or bank and recorded in one step. An expense can be reversed. No GST credit is taken on an expense.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/expenses` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/expenses/page.tsx>)) |
| Runs on | [expenses.py](../../projects/erp-backend/app/api/v1/expenses.py) |
| Needs before it works | Expense ledgers and bank or cash accounts. |

### ERP banking
Import a bank statement file, match each line to entries in the books, book a receipt or payment straight from a line, and see the bank reconciliation statement. Bank rules suggest the ledger or party for a line from its text.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/banking` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/banking/page.tsx>)); bank accounts in ERP `/settings` |
| Runs on | [banking.py](../../projects/erp-backend/app/api/v1/banking.py), [bank_accounts.py](../../projects/erp-backend/app/api/v1/bank_accounts.py), [controls.py](../../projects/erp-backend/app/api/v1/controls.py) |
| Needs before it works | Bank and cash accounts; a statement file downloaded from the bank. There is no automatic bank feed. |

### ERP accounting and books
The double-entry books: chart of accounts, journal and contra vouchers, day book, cash book, bank book, party ledgers, and what customers owe and suppliers are owed by age. Fiscal years can be locked and closed, and a lock date stops back-dated entries. Overdue customers can be sent a reminder by e-mail.

| Row | Detail |
|---|---|
| Customer sees | None (an e-mailed statement or reminder) |
| Staff use | ERP `/accounting` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/accounting/page.tsx>)), `/books` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/books/page.tsx>)), `/ledger` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/ledger/page.tsx>)), `/outstanding` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/outstanding/page.tsx>)), `/vouchers/journal` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/vouchers/journal/page.tsx>)), `/vouchers/contra` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/vouchers/contra/page.tsx>)), `/fiscal-years` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/fiscal-years/page.tsx>)) |
| Runs on | [accounting.py](../../projects/erp-backend/app/api/v1/accounting.py), [books.py](../../projects/erp-backend/app/api/v1/books.py), [ledger.py](../../projects/erp-backend/app/api/v1/ledger.py), [vouchers.py](../../projects/erp-backend/app/api/v1/vouchers.py), [fiscal_years.py](../../projects/erp-backend/app/api/v1/fiscal_years.py), [controls.py](../../projects/erp-backend/app/api/v1/controls.py) |
| Needs before it works | Opening balances and an active fiscal year. `SMTP_*` for statements and reminders; reminders are sent by a person, not on a timer. |

### ERP parties
Customers, suppliers and karigars (craftsmen who do job work) with GSTIN (GST registration number), PAN, credit terms and TDS/TCS flags. A GSTIN can be looked up to fill in the name and address.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/parties` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/parties/page.tsx>)) |
| Runs on | [parties.py](../../projects/erp-backend/app/api/v1/parties.py) |
| Needs before it works | `GSTIN_API_KEY` or `SUREPASS_TOKEN` for the GSTIN lookup; without one, details are typed by hand. |

### ERP inventory and costing
Stock items with HSN code and GST rate, a stock register by weight and purity, gemstone lots that can be split, merged and re-weighed, stock locations with numbered transfers, and manufacturing orders from a bill of materials. Stock is valued at weighted average cost, which is what a sale posts as cost of goods sold.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/inventory` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/inventory/page.tsx>)), `/lots` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/lots/page.tsx>)), `/locations` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/locations/page.tsx>)), `/manufacturing` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/manufacturing/page.tsx>)) |
| Runs on | [inventory.py](../../projects/erp-backend/app/api/v1/inventory.py), [lots.py](../../projects/erp-backend/app/api/v1/lots.py), [locations.py](../../projects/erp-backend/app/api/v1/locations.py), [production.py](../../projects/erp-backend/app/api/v1/production.py), [costing.py](../../projects/erp-backend/app/core/costing.py) |
| Needs before it works | Stock items and opening stock; locations. |

### ERP job work
Metal and stones sent to a karigar on a challan (delivery note), finished pieces received back with the karigar's making-charge bill, and wastage recorded. The screen shows overdue challans, a statement per karigar and the ITC-04 return figures.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/job-work` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/job-work/page.tsx>)) |
| Runs on | [job_work.py](../../projects/erp-backend/app/api/v1/job_work.py) |
| Needs before it works | Karigars entered as parties; stock items. |

### ERP GST and e-invoice
GST registers for output tax, input tax credit and reverse charge; GSTR-1 and GSTR-3B figures with JSON and Excel exports; and the GSTR-2B check, which compares the portal's list of supplier bills with the books. E-invoice (IRN) and e-way bill can be generated through a provider.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/gst` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/gst/page.tsx>)), `/gst/exports` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/gst/exports/page.tsx>)); e-invoice panel on ERP `/sales` |
| Runs on | [gst.py](../../projects/erp-backend/app/api/v1/gst.py), [gstr2b.py](../../projects/erp-backend/app/api/v1/gstr2b.py), [einvoice.py](../../projects/erp-backend/app/api/v1/einvoice.py) |
| Needs before it works | Company GSTIN and state. For e-invoice: `EINVOICE_PROVIDER`, `EINVOICE_BASE_URL`, `EINVOICE_CLIENT_ID`, `EINVOICE_CLIENT_SECRET`, `EINVOICE_USERNAME`, `EINVOICE_PASSWORD`, `EINVOICE_GSTIN`. |

Not finished: returns are not filed from the ERP; it produces files to upload to the GST portal. E-invoice is off (`EINVOICE_PROVIDER` is `disabled`) until a provider is chosen.

### ERP TDS and TCS
TDS (tax deducted when paying a supplier) under section 194Q and on rent, professional fees, contractors and commission; TCS (tax collected from a customer) under section 206C(1H). Both follow party flags and yearly thresholds and post to their own payable accounts.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | Party flags in ERP `/parties`; TDS section on a bill in ERP `/purchases`; "TDS / TCS Register" in ERP `/reports` |
| Runs on | [tds_tcs.py](../../projects/erp-backend/app/tax/tds_tcs.py), [purchases.py](../../projects/erp-backend/app/api/v1/purchases.py), [sales.py](../../projects/erp-backend/app/api/v1/sales.py), [reports.py](../../projects/erp-backend/app/api/v1/reports.py) |
| Needs before it works | `TDS_194Q_ENABLED`, `TCS_206C1H_ENABLED` (both off by default) with their threshold and rate variables; PAN on parties. |

### ERP reports
Trial balance, profit and loss, balance sheet, stock register, production account, GST tax register, age-wise outstanding, cash flow statement, GST annual summary, and sales, purchases and expenses by customer, item, salesperson, vendor or category. The dashboard shows receivables, payables, cash and bank.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/reports` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/reports/page.tsx>)), `/dashboard` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/dashboard/page.tsx>)) |
| Runs on | [reports.py](../../projects/erp-backend/app/api/v1/reports.py), [insights.py](../../projects/erp-backend/app/api/v1/insights.py) |
| Needs before it works | Nothing extra |

### ERP budgets
A yearly budget for each income and expense ledger, shown against the actual figures to date.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/budgets` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/budgets/page.tsx>)) |
| Runs on | [controls.py](../../projects/erp-backend/app/api/v1/controls.py) |
| Needs before it works | Nothing extra |

### ERP recurring profiles
Repeating documents on a schedule. A recurring expense posts itself on the due date and catches up missed periods. A recurring bill or invoice opens ready for a person to save, because an invoice moves stock.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/recurring` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/recurring/page.tsx>)) |
| Runs on | [recurring.py](../../projects/erp-backend/app/api/v1/recurring.py) |
| Needs before it works | Nothing extra |

### ERP approvals (memo / jangad)
In the trade, "approval" means goods sent to a customer to look at before buying (a jangad). A memo moves the pieces to a goods-on-approval location; they are then returned or turned into a sales invoice, and an ageing report shows what is still out. The ERP has no sign-off step for documents.

| Row | Detail |
|---|---|
| Customer sees | None (the printed memo) |
| Staff use | ERP `/memos` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/memos/page.tsx>)) |
| Runs on | [approval_memos.py](../../projects/erp-backend/app/api/v1/approval_memos.py) |
| Needs before it works | Parties and stock items. |

### ERP audit trail
A record of every change in the ERP's books, with sequence numbers and row hashes so a gap or edit shows. `owner`, `admin` and `auditor` see everything; other roles see their own actions. The shop side has its own, simpler audit log in Admin `/logs`.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | "Audit Trail Log" in ERP `/reports` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/reports/page.tsx>)) |
| Runs on | [reports.py](../../projects/erp-backend/app/api/v1/reports.py) |
| Needs before it works | Nothing extra |

### ERP company and users
The company's legal details, GSTIN, address and logo that print on every document; its bank and cash accounts; and the ERP's user accounts with seven roles. Only `owner` and `admin` see these screens.

| Row | Detail |
|---|---|
| Customer sees | None |
| Staff use | ERP `/settings` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/settings/page.tsx>)), `/users` ([page.tsx](<../../projects/erp-frontend/src/app/(dashboard)/users/page.tsx>)) |
| Runs on | [company.py](../../projects/erp-backend/app/api/v1/company.py), [bank_accounts.py](../../projects/erp-backend/app/api/v1/bank_accounts.py), [users.py](../../projects/erp-backend/app/api/v1/users.py), [auth.py](../../projects/erp-backend/app/api/v1/auth.py), [settings_view.py](../../projects/erp-backend/app/api/v1/settings_view.py) |
| Needs before it works | `ADMIN_EMAIL` and `ADMIN_PASSWORD` for the first ERP account; `JWT_SECRET`; `DATABASE_URL`. |

## 3. What the owner must set up

Environment variables are set on the server and never written in this repository. The example files
[.env.backend.example](../../.env.backend.example), [.env.frontend.example](../../.env.frontend.example) and
[.env.erp.example](../../.env.erp.example) list them with empty or sample values.

| What | Variable or settings field | Where it is read | What stops working without it |
|---|---|---|---|
| Payment gateway (Razorpay) | `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET` | store API, [PaymentService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/PaymentService.java) | Online payment for orders, gift cards, savings plans, repairs and quotes; refunds |
| Payment gateway webhook | `RAZORPAY_WEBHOOK_SECRET` | store API, [PaymentWebhookService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/PaymentWebhookService.java) | Completing a payment when the customer closes the page |
| Payment gateway, storefront side | `RAZORPAY_KEY` | storefront, [env-subst.sh](../../docker/env-subst.sh) | The payment window does not open |
| E-mail for the shop | `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | store API, [application.yml](../../projects/store-api/src/main/resources/application.yml) | The API does not start if the first four are missing. With wrong values: no order, repair or appointment e-mails, gift card codes or password reset |
| SMS | `SMS_PROVIDER`, `SMS_API_KEY`, `SMS_SENDER_ID`, `SMS_TEMPLATE_ID`, `SMS_ENDPOINT` | store API, [HttpSmsProvider.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/notification/HttpSmsProvider.java) | SMS messages (e-mail still goes) |
| WhatsApp messages | `WHATSAPP_PROVIDER`, `WHATSAPP_PHONE_NUMBER_ID`, `WHATSAPP_ACCESS_TOKEN`, `WHATSAPP_DEFAULT_LANGUAGE`; template names in Admin, Settings, Messaging | store API, [MetaWhatsAppProvider.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/notification/MetaWhatsAppProvider.java) | WhatsApp messages (e-mail still goes) |
| WhatsApp enquiry number | Settings field `whatsappNumber`; fallback `WHATSAPP_NUMBER` | storefront, [whatsapp-enquiry.service.ts](../../projects/storefront/src/app/services/whatsapp-enquiry.service.ts) | WhatsApp buttons open no chat |
| Photo and file storage (Cloudflare R2) | `R2_ACCESS_KEY`, `R2_SECRET_KEY`, `R2_ENDPOINT`, `R2_BUCKET_NAME`, `R2_PUBLIC_URL` | store API, [S3StorageServiceImpl.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/S3StorageServiceImpl.java) | The API does not start; no product photos, repair and design pictures or certificate files |
| Gold price feed | Settings on Admin, Metal rates: `metalRateProvider`, `metalRateDutyPct`, `metalRatePremiumPct`, `metalRateAutoLockHour`; `GOLDAPI_KEY` only for the `GOLDAPI_IO` provider | store API, [MetalRateService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/MetalRateService.java) | The default feed needs no key. When the feed cannot be reached the board shows indicative fallback figures and the automatic lock is skipped |
| Meta social posting | `META_SOCIAL_ACCESS_TOKEN`, `META_INSTAGRAM_USER_ID`, `META_FACEBOOK_PAGE_ID`, `API_URL` | store API, [MetaSocialPublisher.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/social/MetaSocialPublisher.java) | Approved Instagram and Facebook posts wait in the queue |
| Automation key | `AUTOMATION_API_KEY` (32 or more characters) | store API, [AutomationKeyFilter.java](../../projects/store-api/src/main/java/com/jewelry/backend/security/AutomationKeyFilter.java) | The three shop-side automated teams cannot sign in |
| ERP link, shop side | `ERP_BASE_URL`, `ERP_API_KEY` | store API, [ErpSyncService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/ErpSyncService.java) | Web and counter sales, refunds, advances (savings-plan instalments, gift card sales), savings-plan closure refunds and old-gold purchases stay queued and never reach the books |
| ERP link, ERP side | `ECOMMERCE_API_KEY` (same value as `ERP_API_KEY`), `ECOMMERCE_SETTLEMENT_ACCOUNT_CODE`, `ECOMMERCE_COMPANY_ID`, `ECOMMERCE_OLD_GOLD_MATERIAL_CODE`, `ECOMMERCE_OLD_SILVER_MATERIAL_CODE` | ERP, [config.py](../../projects/erp-backend/app/core/config.py) | The ERP refuses everything the shop sends |
| Shop sign-in and first owner | `JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD` | store API, [application.yml](../../projects/store-api/src/main/resources/application.yml) | The API does not start |
| Shop web addresses | `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS`, `API_URL`, `STOREFRONT_URL`, `SSR_API_URL`, `NG_ALLOWED_HOSTS` | store API, storefront and Admin | Wrong links in e-mails, feeds and label QR codes; the browser cannot reach the API |
| Invoice identity | Settings fields `companyLegalName`, `companyGstin`, `companyPan`, `companyStateCode`, `companyAddress`, `invoiceSeriesPrefix`, `serviceInvoiceSeriesPrefix` | store API, [InvoiceService.java](../../projects/store-api/src/main/java/com/jewelry/backend/service/InvoiceService.java) | Tax invoices lack the seller's details |
| ERP sign-in and database | `JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `DATABASE_URL`, `SYNC_DATABASE_URL` | ERP, [config.py](../../projects/erp-backend/app/core/config.py) | The ERP does not start |
| ERP e-mail | `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM`, `SMTP_FROM_NAME` | ERP, [mailer.py](../../projects/erp-backend/app/core/mailer.py) | E-mailing invoices, quotes, statements and reminders |
| E-invoice and e-way bill provider | `EINVOICE_PROVIDER`, `EINVOICE_BASE_URL`, `EINVOICE_CLIENT_ID`, `EINVOICE_CLIENT_SECRET`, `EINVOICE_USERNAME`, `EINVOICE_PASSWORD`, `EINVOICE_GSTIN`, `EINVOICE_THRESHOLD_INR` | ERP, [config.py](../../projects/erp-backend/app/core/config.py) | IRN and e-way bill generation |
| GSTIN lookup | `GSTIN_API_KEY` or `SUREPASS_TOKEN` | ERP, [parties.py](../../projects/erp-backend/app/api/v1/parties.py) | Filling party details from a GSTIN |
| TDS and TCS switches | `TDS_194Q_ENABLED`, `TDS_194Q_THRESHOLD_INR`, `TDS_194Q_RATE`, `TDS_NO_PAN_RATE`, `TCS_206C1H_ENABLED`, `TCS_206C1H_THRESHOLD_INR`, `TCS_206C1H_RATE` | ERP, [config.py](../../projects/erp-backend/app/core/config.py) | Automatic 194Q deduction and 206C(1H) collection |
| ERP company state | `COMPANY_STATE_CODE`, `COMPANY_STATE_NAME`; company details in ERP `/settings` | ERP, [config.py](../../projects/erp-backend/app/core/config.py) | Choosing CGST/SGST or IGST correctly |

Outside accounts the owner needs, as the code expects them: a Razorpay account, an e-mail (SMTP) account, a
Cloudflare R2 bucket, and, if wanted, a Meta developer app with a WhatsApp Business number and an Instagram
or Facebook page, an SMS provider (MSG91 or a generic HTTP gateway), a Google Merchant Center account, an
e-invoice provider (GSP), and a GSTIN lookup provider.
