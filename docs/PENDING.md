# What is pending

One list of everything that is not done, as of 21 December 2026. It has four parts: what only the owner can do,
what to check after the last release, what the software still does not do, and proposals waiting for a decision.
The detail behind each line is in the document linked beside it. When an item is finished, remove it here and
from that document in the same pull request.

## 1. For the owner

These need a person with the business's accounts, money or stock. No code is waiting on them, but sales are.

| Task | Why it matters |
|---|---|
| Add more products with full details (photos, weight, shape, treatment) through Admin, Quick add | 33 stones is a thin catalogue; the shopping feeds and search need more to show |
| Send stones, photos and videos for the first made-to-order designs, and say which piece each should be | The made-to-order listing is built and waits for its first pieces |
| Buy the shop's own domain and point it at the storefront | Google Merchant Center will not accept a shared address; canonical links and the sitemap follow the domain automatically |
| Complete Razorpay KYC and set the live keys | Online payment, gift cards, savings-plan instalments and repair payments stay unavailable without them |
| Switch the shop's phone to WhatsApp Business | Catalogue, quick replies and business hours in the chat customers already use |
| Open a Google Merchant Center account once the domain and payments are live | The Google feed is ready and has nowhere to go |
| Set `BACKUP_PASSPHRASE` on both servers | Off-site backups stay switched off without it ([deploy/README.md](../deploy/README.md)) |
| Rotate the automation key together with the developer | It is due for a change, and the server and the scheduled agents must switch at the same moment |
| Check the trust badges on the home page ("100% BIS Hallmarked", "Insured Delivery") and the founding year on the About page | They are claims only the owner can confirm; edit them in Admin, Settings |

## 2. To check after the last release

Built and released, but only seen working in tests or a local run. Each needs one real use.

| Feature | What to do once |
|---|---|
| Counter sale (Admin, Counter sale) | Record one small sale, download the invoice, and confirm it reaches the ERP under the right ledger |
| Counter sale from a shop's stock | Record one sale with a shop chosen under "Pieces taken from"; confirm in Admin, Stock that the shop's count went down and the main stock did not |
| Refund of a counter sale in the ERP | Refund one counter sale paid in cash and hand the money back; confirm the ERP shows the credit note and a payment out of the cash ledger (out of the bank account for UPI, card or bank transfer) |
| Review moderation (Admin, Reviews) | Approve one review and confirm it appears on the product page |
| Made-to-order piece | Tick "Made to order" on one draft product; confirm the product page, the missing cash-on-delivery option and the due date on the order |
| Gift card and savings plan in the ERP | After the first gift card sale and the first plan closure, confirm the entries in the ERP day book |
| ERP bill scan | Attach a scan to one purchase bill and open it again |
| Clean-up of bill scans | More than a day after choosing a scan for a bill that was never saved, upload another scan; confirm the scans on saved bills still open (the ERP's log says how many unused files were removed) |
| Ring builder quote request | Send one request and confirm it arrives in Admin, Inquiries and Leads |

## 3. What the software does not do yet

Grouped by how much they are likely to matter. Each is described in [business/modules.md](business/modules.md)
under the module named.

### Will be felt soon

| Gap | Module |
|---|---|
| No courier connection: staff type the tracking number, and every valid pincode is told delivery is available | Orders and invoices |
| A made-to-order order does not raise the workshop job in the ERP; staff raise the challan by hand | Made-to-order pieces |
| The software records the money paid back on a closed savings plan but does not pay it | Treasure Chest savings plan |
| A design enquiry cannot be turned into a quote or an order from its screen | Custom design and builder |

### Fine for now

| Gap | Module |
|---|---|
| Admin stock transfers and stock takes are not sent to the ERP, which keeps its own stock | Stores and stock |
| A staff-issued gift card leaves that part of an invoice open in the ERP | Gift cards |
| A gift card spent, restored and spent again by another customer needs a manual transfer in the ERP | Gift cards |
| A customer is not told when a review is approved or rejected | Reviews |
| The counter-sale search shows the main stock figure only; a shop's own count is checked when the sale is saved | Counter sale |
| The software records the refund of a counter sale but does not move the money; staff hand it back the way it was paid | Counter sale |
| A new journal guide needs a developer, and the sitemap's list of guides is a second copy | Journal (buying guides) |
| The newsletter box stores addresses, but nothing sends a newsletter | Notifications |
| A bill form left open more than 24 hours after its scan was chosen can be saved pointing at a scan that was already cleared; "View scan" then says the scan is no longer on file | ERP purchases |
| GST returns are produced as files to upload; e-invoice is switched off until a provider is chosen | ERP GST and e-invoice |
| Only Admin and Manager can complete a refund (the owner confirmed this is intended) | Returns |
| The chat bubble on the storefront gives fixed replies; it is not a live chat | [business/overview.md](business/overview.md) |

Technical gaps of interest to a developer only (unused permission key, token lifetimes, missing contract files)
are listed at the end of each file under [technical/](technical/).

## 4. Waiting for a decision

| Proposal | What it needs | Where it is argued |
|---|---|---|
| Compare the production store schema with the code to find leftover columns | The owner's permission to read table and column names (no data) on the server. Still waiting for that permission | [database/review.md](database/review.md), section 4.3 |
| Record certificates, or remove the certificate lookup | A product decision: are certificates issued often enough to keep a register? | [database/review.md](database/review.md), section 4.4 |
| Slim the `products` table | Wait until idols, strands or sets are actually listed | [database/review.md](database/review.md), section 4.1 |
| Fold the store and the ERP into one backend | A long rewrite; not recommended before there are sales | [BACKEND_CONSOLIDATION.md](BACKEND_CONSOLIDATION.md) |
