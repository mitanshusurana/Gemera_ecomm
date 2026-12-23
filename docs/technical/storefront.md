# Storefront

The customer site: Angular 20 with server-side rendering, in [projects/storefront](../../projects/storefront).
It talks only to the store API ([store-api.md](store-api.md)). The system view is in
[architecture.md](architecture.md). Commands are in [README.md](../../README.md); conventions in
[AGENTS.md](../../AGENTS.md).

## 1. Folder structure

```
projects/storefront/
  public/                 static files copied as-is (manifest.json, logo images)
  tailwind.config.js      design tokens (colours, fonts, animation)
  tsconfig.app.json
  src/
    index.html            fonts, meta tags
    main.ts               browser bootstrap
    main.server.ts        server bootstrap
    server.ts             Express server: SSR, robots.txt, sitemap.xml
    styles.css            Tailwind import and the shared component classes
    environments/         environment.ts (dev), environment.prod.ts (placeholders)
    types/razorpay.d.ts   typing for the Razorpay checkout global
    app/
      app.ts              root component: header, the only <main>, footer, global widgets
      app.config.ts       providers (router, HttpClient, interceptors, image loader)
      app.config.server.ts, app.routes.server.ts   SSR providers and render mode
      app.routes.ts       every route
      app.animations.ts   route transition
      pages/              one standalone component per route, inline template
      components/         shared UI (header, footer, modals, account panels, widgets)
      services/           API clients and client-side state
      interceptors/       auth.interceptor.ts, error.interceptor.ts
      guards/             auth.guard.ts
      pipes/              currency-convert.pipe.ts
      core/               models, DTOs, constants, global error handler
```

The Angular project name is `storefront` in [angular.json](../../angular.json). The build output is
`dist/storefront` with `browser/` and `server/` folders. `package.json`, `angular.json` and `.postcssrc.json`
sit at the repository root and are shared with the admin project.

Components under `components/`:

| File | Role |
|---|---|
| `header.ts`, `footer.ts` | Fixed two-tier header (96px) and the footer; the footer reads company details from settings and links to the journal |
| `gold-rate-ticker.ts` | Today's metal rate strip |
| `quick-view-modal.ts`, `size-guide-modal.ts`, `virtual-try-on.ts` | Product overlays; the try-on uses the device camera |
| `appointment-slot-picker.ts` | Slot grid shared by the appointments page and the account panel |
| `account-appointments.ts`, `account-exchange.ts`, `account-notifications.ts`, `account-repairs.ts`, `account-returns.ts` | Panels embedded in the account page |
| `toast-container.ts` | Renders `ToastService` messages |
| `whatsapp-button.ts`, `chat-widget.ts`, `cookie-consent.ts` | Floating widgets rendered by `app.ts` on every page |

## 2. Routes

Source: [app.routes.ts](../../projects/storefront/src/app/app.routes.ts). Every page is a lazy
`loadComponent` entry. Page files are under `projects/storefront/src/app/pages/`.

| Path | Page file | Purpose | Guard |
|---|---|---|---|
| `/` | `home.ts` | Home: hero with links to each stone in stock, featured products, how a piece is made, price simulator and newsletter sign-up, driven by the `home.*` settings |  |
| `/login` | `login.ts` | Sign in and register |  |
| `/forgot-password` | `forgot-password.ts` | Request a password reset e-mail |  |
| `/reset-password` | `reset-password.ts` | Set a new password from the e-mailed token |  |
| `/products` | `products.ts` | Catalogue listing with filters, search, compare and wishlist actions. `?category=<slug>` and `?search=<text>` decide what is shown; each category sets its own heading, title, description and canonical address |  |
| `/products/:id` | `product-detail.ts` | Product detail: gallery, price, approved reviews and the review form, appointment and WhatsApp enquiry, back-in-stock request |  |
| `/p/:sku` | `sku-redirect.ts` | Target of the QR code on printed labels; looks the SKU up and redirects to `/products/:id` |  |
| `/builder` | `builder.ts` | Jewellery builder in four steps (type, stone from stock, design choices, review); ends in a quote request or a WhatsApp chat, not in the cart |  |
| `/compare` | `compare.ts` | Side-by-side comparison of products in the compare list |  |
| `/cart` | `cart.ts` | Shopping bag |  |
| `/checkout` | `checkout.ts` | Address, payment (Razorpay or cash on delivery; an address outside India goes to WhatsApp instead), coupons, gift card, loyalty points, Treasure plan |  |
| `/track-order` | `track-order.ts` | Order tracking by order number or id | `authGuard` |
| `/verify-certificate` | `verify-certificate.ts` | Lab report lookup by report number: "Report on record" with the details held, a link to the product when there is one, and "Download PDF" |  |
| `/gift-card` | `gift-card.ts` | Buy a gift card and check a balance |  |
| `/exchange` | `exchange.ts` | Old gold exchange: live estimate, request form, tracking by request number and phone |  |
| `/wishlist` | `wishlist.ts` | The customer's wishlist |  |
| `/account` | `account.ts` | Profile, addresses, orders, invoices, loyalty, and panels for appointments, repairs, returns, exchange and notification preferences | `authGuard` |
| `/order-confirmation` | `order-confirmation.ts` | Thank-you page after an order, with invoice download |  |
| `/rfq` | `rfq-request.ts` | Request for quote for a custom piece; accept a quote and pay |  |
| `/treasure` | `treasure-chest.ts` | Treasure plan: enrol, pay installments, see the balance |  |
| `/gold-rate` | `gold-rate.ts` | Daily metal rate board, 30-day history and a value calculator |  |
| `/stores` | `store-locator.ts` | Store locator |  |
| `/about` | `about.ts` | About page |  |
| `/contact` | `contact.ts` | Contact details and an inquiry form |  |
| `/privacy` | `privacy.ts` | Privacy notice |  |
| `/returns/new/:orderId` | `return-new.ts` | Raise a return or exchange request on a delivered order | `authGuard` |
| `/returns/mine` | `returns-mine.ts` | The customer's return requests | `authGuard` |
| `/returns` | `policies.ts` | Shipping, returns and cancellation policy |  |
| `/appointments` | `appointments.ts` | Book a consultation: type, store and slot |  |
| `/shipping` | (redirect) | Redirects to `/returns` |  |
| `/cancellation` | (redirect) | Redirects to `/returns` |  |
| `/terms` | `terms.ts` | Terms and conditions |  |
| `/journal` | `journal.ts` | Journal: the list of published buying guides, read from the store API |  |
| `/journal/:slug` | `journal-article.ts` | One buying guide, read from the store API; an unknown slug or a draft shows "not found" and answers 404 when rendered on the server, and a failed API call answers 503 |  |
| `/custom-design` | `custom-design.ts` | Custom design inquiry form |  |
| `/repairs` | `repairs.ts` | Repair and service catalogue with the request form |  |
| `/repairs/track` | `repair-track.ts` | Track a repair job by number and phone; approve the estimate and pay |  |
| `/repairs/track/:jobNumber` | `repair-track.ts` | Same page with the job number in the URL |  |
| `/**` | (redirect) | Any unknown path redirects to home |  |

39 route entries: 36 pages, 3 redirects (including the wildcard), 4 guarded.

`authGuard` ([auth.guard.ts](../../projects/storefront/src/app/guards/auth.guard.ts)) checks
`AuthService.isAuthenticated()` and otherwise redirects to `/login?returnUrl=<url>`. Four routes use it:
`/account`, `/track-order` and the two return pages. `/track-order` is guarded because
`GET /api/v1/orders/track/{id}` answers only a signed-in caller. Other pages that behave differently for a
signed-in customer decide in their own template; `checkout.ts`, for example, shows a sign-in prompt when
`isAuthenticated()` is false.

## 3. Services and API paths

Paths are relative to `environment.apiUrl`, which ends in `/api/v1`. Most services build their base URL with
[ApiConfigService](../../projects/storefront/src/app/services/api-config.service.ts)`.getEndpoint()`; a few
read `environment.apiUrl` directly. The access rule for each path is in the endpoint table of
[store-api.md](store-api.md).

| File | Calls |
|---|---|
| `appointment.service.ts` | `POST /appointments`, `GET /appointments/slots`, `GET /appointments/mine`, `POST /appointments/{id}/cancel`, `POST /appointments/{id}/reschedule` |
| `auth.service.ts` | `POST /auth/register`, `POST /auth/login`, `POST /auth/logout`, `POST /auth/refresh`, `POST /users/addresses`, `PUT /users/addresses/{id}`, `DELETE /users/addresses/{id}`, `PUT /users/profile`, `GET /users/loyalty`, `POST /auth/forgot-password`, `POST /auth/reset-password`, `POST /users/change-password`, `GET /users/me` |
| `cart.service.ts` | `GET /cart`, `POST /cart/items`, `POST /cart/options`, `PUT /cart/items/{itemId}`, `DELETE /cart/items/{itemId}`, `POST /cart/apply-coupon`, `POST /cart/apply-gift-card`, `DELETE /cart/gift-card`, `POST /cart/apply-treasure`, `DELETE /cart/treasure`, `POST /cart/apply-points`, `DELETE /cart/points` |
| `certificate.service.ts` | `GET /certificates/{reportNumber}`, `GET /certificates/{reportNumber}/download` |
| `currency.service.ts` | `GET` to a third-party IP-to-currency service |
| `email-notification.service.ts` | `POST /email/subscribe` |
| `exchange.service.ts` | `GET /exchange/quote`, `POST /exchange/requests`, `GET /exchange/requests/mine`, `POST /exchange/requests/{id}/cancel`, `GET /exchange/requests/track/{requestNumber}` |
| `gift-card.service.ts` | `POST /gift-cards/purchase`, `POST /gift-cards/{giftCardId}/confirm`, `GET /gift-cards/{code}/balance` |
| `inquiry.service.ts` | `POST /inquiries` (the custom-design form and the builder's quote request) |
| `journal.service.ts` | `GET /journal`, `GET /journal/{slug}` |
| `loyalty.service.ts` | `GET /loyalty/me` |
| `metal-rate.service.ts` | `GET /metal-prices/today`, `GET /metal-prices/history` |
| `notification-preference.service.ts` | `GET /users/me/notification-preferences`, `PUT /users/me/notification-preferences` |
| `order.service.ts` | `POST /orders`, `GET /orders/{orderId}`, `GET /orders/track/{orderId}`, `POST /orders/{orderId}/payment-order`, `GET /orders`, `GET /orders/{orderId}/invoice` |
| `payment.service.ts` | `POST /payments/razorpay-order`, `POST /payments/verify`, `POST /transactions/failure` |
| `product.service.ts` | `GET /products`, `GET /products/facets`, `GET /products/{productId}`, `GET /products/sku/{sku}`, `GET /products/categories`, `GET /products/search`, `GET /products/delivery-availability`, `GET /products/{productId}/similar`, `POST /products/{productId}/view` |
| `repair.service.ts` | `POST /repairs/requests`, `GET /repairs/mine`, `GET /repairs/track/{jobNumber}`, `POST /repairs/{jobNumber}/approve-estimate`, `POST /repairs/{jobNumber}/payments/order`, `POST /repairs/{jobNumber}/payments/verify`, `GET /repairs/{jobNumber}/invoice`, `POST /repairs/photos` |
| `return.service.ts` | `GET /orders/{orderId}/returns/eligibility`, `POST /orders/{orderId}/returns`, `GET /returns/mine`, `POST /returns/{rmaNumber}/cancel` |
| `review.service.ts` | `POST /reviews`, `GET /reviews/product/{productId}` |
| `rfq.service.ts` | `POST /rfq/requests`, `GET /rfq/requests/user/{userId}`, `POST /rfq/requests/{id}/accept` |
| `setting.service.ts` | `GET /settings` |
| `store.service.ts` | `GET /stores` |
| `treasure.service.ts` | `GET /treasure/config`, `POST /treasure/enroll`, `GET /treasure/account`, `POST /treasure/account/installments/order`, `POST /treasure/account/installments/{installmentId}/confirm`, `GET /treasure/account/installments`, `GET /treasure/accounts/{accountId}/redeemable` |
| `wishlist.service.ts` | `GET /users/wishlist`, `POST /users/wishlist`, `DELETE /users/wishlist/{productId}` |

24 service files make HTTP calls; 97 distinct calls.

One page calls the API without a service: `pages/product-detail.ts` posts to `/notifications/stock` for the
"notify me when back in stock" form.

Services with no HTTP calls of their own:

| Service | Role |
|---|---|
| `api-config.service.ts` | Holds `environment.apiUrl` and builds endpoint URLs |
| `builder.service.ts` | The jewellery builder's selections (type, stone, style, metal, size, engraving, current step) and its static option lists. Styles, metals and sizes carry no price |
| `category-label.service.ts` | Maps category system names to display names, using `ProductService.getCategories()` |
| `compare.service.ts` | In-memory compare list |
| `history.service.ts` | Recently viewed products in `localStorage` (browser only) |
| `razorpay-checkout.service.ts` | Loads the Razorpay checkout script and opens the payment modal |
| `seo.service.ts` | Title, meta, Open Graph and JSON-LD tags; clears page-scoped tags on navigation. `PAGE_TAGS` holds the title and description of pages that do not set their own |
| `shop-menu.service.ts` | The stone links in the header, footer, home page and help bubble, built from the categories that have something on sale |
| `toast.service.ts` | Toast queue |
| `whatsapp-enquiry.service.ts` | Builds `wa.me` links with the current product or order as context; a product context can carry extra `notes` lines, which the builder uses for the design choices. `questionLink()` sends a typed question, and the `bag` context sends the cart when checkout cannot take the payment |

`cart.service.ts` keeps a guest cart in `localStorage` (key `guest_cart`) and only calls the API for a
signed-in customer. `currency.service.ts` converts displayed prices with the `usdRate`, `eurRate` and
`gbpRate` settings; it makes one third-party call to guess the visitor's currency, and only after cookie
consent.

The builder ([builder.ts](../../projects/storefront/src/app/pages/builder.ts)) finds its stones in the
browser. The API has no item-type filter, so the page reads the published catalogue with
`ProductService.getProducts` (newest first, pages of 100, at most 10 pages) and the category tree with
`getCategories()`. It keeps the products whose category has the item type `LOOSE_GEMSTONE` and that are not
sold out. "Request a quote for this design" is one `POST /inquiries`. Its `concept` text is kept to
1,000 characters (`MAX_CONCEPT_LENGTH` in `builder.ts`) so staff can read it at a glance: the choices, then
the stone's name (shortened only when needed), SKU and product URL. The `custom_inquiries.concept` column is
`TEXT`; the free-text form at `/custom-design` sends its text whole. "Ask on WhatsApp" builds a `wa.me` link
with the same choices. Nothing is added to the cart.

The journal reads the store API. Staff write the guides in the Admin, and
[journal.service.ts](../../projects/storefront/src/app/services/journal.service.ts) fetches the published
ones; the file `core/journal-articles.ts`, which held six guides as typed data, is gone.

- `journal.ts` lists the guides from `GET /journal`, newest first, and writes the `ItemList` JSON-LD once the
  list has arrived. It shows a line of its own while loading, when the call fails, and when no guide is
  published.
- `journal-article.ts` follows the slug in the route. A slug that could not be a real one (anything but
  lower-case letters, digits and single hyphens) is "not found" without a call; otherwise it asks
  `GET /journal/{slug}`. A 404 shows "We could not find that guide"; any other failure shows "We could not
  load that guide". A found guide gets `Article` and breadcrumb JSON-LD; a guide without a summary uses its
  title as the description.
- A guide's body is plain text. `parseJournalBody()` in `journal.service.ts` splits it into sections: a
  line that starts with `## ` is a heading, a blank line ends a paragraph, and lines with no blank line
  between them are joined. The template prints headings and paragraphs by interpolation only, never as
  HTML, so mark-up typed into a guide is shown as typed.
- "More guides" at the foot of an article offers up to three other published guides, taken from
  `GET /journal`; the block is left out when that list cannot be read or holds no other guide.

`review.service.ts` posts a review and reads a product's reviews. The API returns approved reviews only and
stores a new review as pending, so `product-detail.ts` does not add a submitted review to the list; it tells
the customer the review will appear once it has been approved. The decision itself reaches the customer by
e-mail from the store API, not through the storefront.

The verify page ([verify-certificate.ts](../../projects/storefront/src/app/pages/verify-certificate.ts))
heads a found report "Report on record", not "Verified Authentic": the shop holds the details, the
laboratory is the one that can confirm the grading. "Download PDF" fetches
`GET /certificates/{reportNumber}/download`, which returns the uploaded report when it is a PDF and
otherwise a one-page summary of the record.

## 4. Interceptors and guards

Registered in [app.config.ts](../../projects/storefront/src/app/app.config.ts) with `HTTP_INTERCEPTORS`.

| File | Behaviour |
|---|---|
| [auth.interceptor.ts](../../projects/storefront/src/app/interceptors/auth.interceptor.ts) | Adds `Authorization: Bearer <token>` to requests whose URL contains `/api/`. Skips `/auth/login` and `/auth/logout`. On a 401 or 403 from the API it calls `AuthService.refreshToken()` once, queues other failed requests until the new token arrives, then retries. If the refresh fails it clears the session |
| [error.interceptor.ts](../../projects/storefront/src/app/interceptors/error.interceptor.ts) | 15-second timeout on every request. Turns failures into one toast. Failed reads (GET, HEAD) with status 0, 404 or a timeout stay silent so pages can show their own empty state. Cart 401/403 responses stay silent because guests use the local cart. Identical messages within four seconds are shown once |
| [auth.guard.ts](../../projects/storefront/src/app/guards/auth.guard.ts) | See section 2 |
| [global-error-handler.ts](../../projects/storefront/src/app/core/global-error-handler.ts) | Angular `ErrorHandler`; HTTP errors are left to `ErrorInterceptor` |

Session state: `AuthService` stores the access token under `authToken` and the refresh token under
`refreshToken` in `localStorage`, guarded by `isPlatformBrowser`. On the server there is no token.

`app.config.ts` also registers an `APP_INITIALIZER` that calls `TreasureService.loadConfig()` and an
`IMAGE_LOADER` that turns an object key into a URL on the image bucket.

## 5. SSR, runtime configuration and design system

### SSR

- [server.ts](../../projects/storefront/src/server.ts) is an Express app. It serves `dist/browser` as static
  files with a one-year cache and passes everything else to `AngularNodeAppEngine`.
- It sets the engine's `allowedHosts` from `NG_ALLOWED_HOSTS` before Angular is imported. `localhost` and
  `127.0.0.1` are always allowed for the container health check. A request for any other host is not
  server-rendered.
- The engine is created with `trustProxyHeaders` naming `x-forwarded-for`, `x-forwarded-host` and
  `x-forwarded-proto`, the three headers the reverse proxy adds. Angular SSR answers a request that carries any
  other `X-Forwarded-*` header with the empty client-side shell, so a proxy that adds more headers needs them
  listed here. To check a deployment: `curl -s https://<host>/ | wc -c` should be well over 100 KB; about 15 KB
  means the shell was served.
- [app.routes.server.ts](../../projects/storefront/src/app/app.routes.server.ts) renders every route on the
  server (`RenderMode.Server`); nothing is prerendered at build time.
- A page can set the HTTP status of its server render through Angular's `RESPONSE_INIT` token.
  [journal-article.ts](../../projects/storefront/src/app/pages/journal-article.ts) does: an unknown slug or
  a draft answers 404, and a guide that could not be fetched (the API is down or answers with an error)
  answers 503, so a search engine does not drop a real guide because of a passing fault. In the browser the
  token is absent and the page only shows its "not found" or "could not load" text.
- Code that touches `window`, `document` or `localStorage` must check the platform first
  (`isPlatformBrowser` or a `typeof` test). `AuthService`, `HistoryService`, `RazorpayCheckoutService` and
  `WhatsappEnquiryService` show the pattern.
- `GET /robots.txt` is generated by `server.ts`. It names `https://<host>/sitemap.xml` only when the request
  host is in the allowed list and an API URL is configured.
- `GET /sitemap.xml` is fetched from the store API (`<SSR_API_URL or API_URL>/sitemap.xml`) and passed on with
  a one-hour cache header. It answers 404 when no API URL is set and 502 when the API call fails.
- The port and bind address come from `PORT` (default 4000) and `HOST`.
- `npm run build:validate` runs [scripts/validate-build.js](../../scripts/validate-build.js) against the SSR
  output; the Docker image build runs it too.

### Runtime environment substitution

One image serves every environment.

1. [environment.prod.ts](../../projects/storefront/src/environments/environment.prod.ts) holds tokens such as
   `PLACEHOLDER_API_URL` instead of values. The production build compiles them into the bundles.
2. At container start the image runs [docker/env-subst.sh](../../docker/env-subst.sh) and then the server
   ([docker/frontend.Dockerfile](../../docker/frontend.Dockerfile)).
3. The script replaces each token in the `.js` and `.mjs` files under `/app/dist` with the matching
   environment variable:

| Token | Variable | Where it is replaced |
|---|---|---|
| `PLACEHOLDER_API_URL` | `API_URL` | Browser bundle; also the server bundle when `SSR_API_URL` is unset |
| `PLACEHOLDER_API_URL` | `SSR_API_URL` | Server bundle |
| `PLACEHOLDER_RAZORPAY_KEY` | `RAZORPAY_KEY` | Both |
| `PLACEHOLDER_WHATSAPP_NUMBER` | `WHATSAPP_NUMBER` | Both |
| `PLACEHOLDER_COMPANY_ADDRESS`, `_PHONE`, `_EMAIL`, `_INSTAGRAM`, `_FACEBOOK` | `COMPANY_ADDRESS`, `COMPANY_PHONE`, `COMPANY_EMAIL`, `COMPANY_INSTAGRAM`, `COMPANY_FACEBOOK` | Both |

A variable that is unset leaves its token in place; the script does not fail. `environment.ts` is used by
`ng serve` and points at a local API.

Company contact details have a second source: `GET /api/v1/settings` returns the values saved in the admin
Settings page. [setting.service.ts](../../projects/storefront/src/app/services/setting.service.ts) loads them
and also parses the `home.*` keys (hero copy, trust badges, the price simulator) with defaults.

### Design system

- [DESIGN.md](../../DESIGN.md) is the written specification: white and parchment canvases, ink text, hairline
  borders, pill buttons, photography first. Gold `#D4AF37` is the only action colour.
- [tailwind.config.js](../../projects/storefront/tailwind.config.js) holds the tokens (colour ramps, fonts,
  keyframes).
- [styles.css](../../projects/storefront/src/styles.css) imports Tailwind v4 (`@import "tailwindcss"`), loads
  the config with `@config`, and defines the shared classes: `btn-apple-pill`, `btn-apple-pill-secondary`,
  `btn-apple-dark`, `btn-outline`, `btn-ghost`, `input-field`, `label-caps`, `badge`, `card`, `card-hover`,
  `store-utility-card`, `sub-nav-frosted`, `product-surface-shadow`, `active-press`, `skeleton`,
  `custom-scrollbar`, `hide-scrollbar`.
- PostCSS uses `@tailwindcss/postcss` ([.postcssrc.json](../../.postcssrc.json)). There are no
  `@tailwind base/components/utilities` directives.
- Fonts (Inter and Playfair Display) are loaded once in [index.html](../../projects/storefront/src/index.html).

## 6. Conventions

These come from [AGENTS.md](../../AGENTS.md); that file is the authority.

- Standalone components with inline `template:` strings. Signals for state. `ChangeDetectionStrategy.OnPush`
  on presentational components.
- New routes are lazy `loadComponent` entries in `app.routes.ts`.
- `app.ts` renders the only `<main>` and pads it `pt-[96px]` for the fixed header. Pages use `<div>` or
  `<section>` roots and add no header offset of their own.
- Reuse the shared classes before writing new button or card markup. No gradient backgrounds. No shadows on
  cards, buttons or text; `product-surface-shadow` is the one product shadow.
- Use the hex tokens already in use (`#1d1d1f`, `#6e6e73`, `#7a7a7a`, `#e0e0e0`, `#f5f5f7`, `#fafafc`,
  `#1c1c1e`) or the named tokens in the Tailwind config.
- HTTP goes through the services and interceptors. The base URL comes from `environment.apiUrl`.
- No `window` or `document` access without a platform check.
- Rules for bare elements (`h1`, `p`, `a`) belong inside `@layer base` in `styles.css`. Outside a layer they beat
  every Tailwind utility, so a heading's own size or colour is ignored.
- Checks before finishing: `npx tsc --noEmit -p projects/storefront/tsconfig.app.json` and
  `npx ng build storefront --configuration production`.

## Known gaps

- The builder's option lists
  ([builder.service.ts](../../projects/storefront/src/app/services/builder.service.ts)) are written in the
  source, not read from the API.
- The journal depends on the store API at render time. When the API cannot be reached, an article page
  answers 503 during SSR and shows "We could not load that guide"; the list page shows that the guides could
  not be loaded but still answers 200.
- A journal guide can hold headings and paragraphs only: no pictures, links, lists or emphasis.
- The builder reads at most 1,000 products (10 pages of 100, newest first) to find loose stones. A stone
  older than that is not offered.
- The storefront itself shows a customer nothing about a review's decision; the store API e-mails it. After
  a rejection the customer may send a new review; while a review is pending or approved a second one is
  answered "You have already reviewed this product".
- [seo.service.ts](../../projects/storefront/src/app/services/seo.service.ts) builds canonical links, Open Graph
  URLs and structured data from the address the shop is served from (the browser's origin, or the request's
  origin during SSR). It also honours a `site.baseUrl` setting, but `GET /api/v1/settings` does not return that
  key and no admin field writes it, so the override is unused.
- The image bucket URL is written in `app.config.ts` and `index.html` rather than read from `environment`.
- `environment.ts` (development) contains literal contact details instead of placeholders.
