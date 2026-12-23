# What is pending

One list of everything that is not done, as of 22 December 2026. It has five parts: what only the owner can do,
what to check after the last release, what the software still does not do, proposals waiting for a decision,
and what each open item needs before work on it can start. The detail behind each line is in the document
linked beside it. When an item is finished, remove it here and from that document in the same pull request.

On 21 December 2026 the owner asked for the pending items to be done. The batch that followed did every item
that needed nothing more from him. Each item still in section 5 waits for the decision or the account named
beside it. The batch left a few small limits of its own; they are in section 3.

## 1. For the owner

These need a person with the business's accounts, money or stock. No code is waiting on them, but sales are.

| Task | Why it matters |
|---|---|
| Add more products with full details (photos, weight, shape, treatment) through Admin, Quick add | 33 stones is a thin catalogue; the shopping feeds and search need more to show |
| Send stones, photos and videos for the first made-to-order designs, and say which piece each should be | The made-to-order listing is built and waits for its first pieces |
| Buy the shop's own domain and point it at the storefront | Google Merchant Center will not accept a shared address; canonical links and the sitemap follow the domain automatically |
| Complete Razorpay KYC and set the live keys, on both servers | On 22 December 2026 the live site was found to be running on Razorpay test keys: a real card could not pay, and a test card could have marked an order as paid. The shop now shows online payment as not available until live keys are set. Gift cards, savings-plan instalments and repair payments wait for the same keys |
| Fill in Admin, Settings, Policies: returns, shipping, cancellation, warranty and the grievance officer's name and contact | The public pages have no text of their own until then, and Razorpay normally asks to see them during KYC |
| Switch the shop's phone to WhatsApp Business | Catalogue, quick replies and business hours in the chat customers already use |
| Open a Google Merchant Center account once the domain and payments are live | The Google feed is ready and has nowhere to go |
| Set `BACKUP_PASSPHRASE` on both servers | Off-site backups stay switched off without it ([deploy/README.md](../deploy/README.md)) |
| Rotate the automation key together with the developer | It is due for a change, and the server and the scheduled agents must switch at the same moment |
| Confirm the founding year on the About page; add "100% BIS Hallmarked" or "Insured Delivery" back to the home page (Admin, Settings, trust badges) only once they are true | Claims only the owner can confirm. Since 22 Dec 2026 the home page defaults show only what the gemstone listings back up |
| Add the shops in Admin, Stores | The store list is empty. Until a shop exists, the store locator shows nothing, appointments have no store to book, and a counter sale cannot be taken from a shop's own stock |

## 2. To check after the last release

Built and released, but only seen working in tests or a local run. Each needs one real use.

| Feature | What to do once |
|---|---|
| Checkout without online payment | Go to the payment step with one stone in the bag: online payment says "Not available yet" and cash on delivery is chosen. When the live keys are set, confirm it becomes available and take one small real payment |
| Policies (Admin, Settings, Policies) | Save the returns text and confirm it on `/returns` |
| Counter sale (Admin, Counter sale) | Record one small sale, download the invoice, and confirm it reaches the ERP under the right ledger |
| Counter sale from a shop's stock | Record one sale with a shop chosen under "Pieces taken from"; confirm in Admin, Stock that the shop's count went down and the main stock did not |
| Refund of a counter sale in the ERP | Refund one counter sale paid in cash and hand the money back; confirm the ERP shows the credit note and a payment out of the cash ledger (out of the bank account for UPI, card or bank transfer) |
| Review moderation (Admin, Reviews) | Approve one review and confirm it appears on the product page |
| Made-to-order piece | Tick "Made to order" on one draft product; confirm the product page, the missing cash-on-delivery option and the due date on the order |
| Gift card and savings plan in the ERP | After the first gift card sale and the first plan closure, confirm the entries in the ERP day book |
| ERP bill scan | Attach a scan to one purchase bill and open it again |
| Clean-up of bill scans | More than a day after choosing a scan for a bill that was never saved, upload another scan; confirm the scans on saved bills still open (the ERP's log says how many unused files were removed) |
| Ring builder quote request | Send one request and confirm it arrives in Admin, Inquiries and Leads |
| Certificate register (Admin, Certificates) | Add one certificate with its PDF and the SKU of its product; look the report number up at `/verify-certificate` on the storefront, follow "View product" and download the PDF |
| Journal guides edited in the Admin (Admin, Journal) | Change the text of one guide and publish one new guide; confirm both on the storefront's Journal and the new one in `/sitemap.xml` |
| Staff-issued gift card in the ERP | Issue one card paid in cash and one "Not paid: given by the shop", and spend both. Confirm in the ERP that the paid card arrived as an advance and was set off against its sale, that the free card was booked to "Gift Cards & Goodwill Given", and that both invoices are settled |
| Custom piece sold from an enquiry | Press "Create sale" on one enquiry in Admin, Inquiries, add the custom piece with its price and record the sale; confirm the invoice names the piece and the enquiry is Closed |
| Enquiry status (Admin, Inquiries) | Change the status of one enquiry and confirm it is still changed after the page is reloaded (this never worked before the fix) |
| Review decision e-mail | Approve one review and reject another with a staff note; confirm each customer gets one e-mail and that the note is not in it |

## 3. What the software does not do yet

Grouped by how much they are likely to matter. Each is described in [business/modules.md](business/modules.md)
under the module named.

### Will be felt soon

| Gap | Module |
|---|---|
| No courier connection: staff type the tracking number, and every valid pincode is told delivery is available | Orders and invoices |
| A made-to-order order does not raise the workshop job in the ERP; staff raise the challan by hand | Made-to-order pieces |
| The software records the money paid back on a closed savings plan but does not pay it | Treasure Chest savings plan |

### Fine for now

| Gap | Module |
|---|---|
| Admin stock transfers and stock takes are not sent to the ERP, which keeps its own stock | Stores and stock |
| A gift card that staff issued before the Admin asked how it was paid for (it carries no payment mode) still leaves that part of an invoice open in the ERP | Gift cards |
| A gift card spent, restored and spent again by another customer needs a manual transfer in the ERP | Gift cards |
| The search results on the counter-sale screen show the main stock figure; a shop's own count shows once the piece is on the bill | Counter sale |
| A custom piece sold at the counter is taxed at the default GST rate and printed under HSN 7113, whatever it is | Counter sale |
| The software records the refund of a counter sale but does not move the money; staff hand it back the way it was paid | Counter sale |
| A design enquiry becomes a sale only as a counter sale, for money staff have already taken; the software sends the customer no quote and no payment link for it | Custom design and builder |
| If every journal guide is deleted, the six original guides come back when the store API next restarts | Journal (buying guides) |
| The certificate file goes through the product-photo upload: only the Admin screen checks that it is a PDF or a picture of 10 MB or less, and a photo of a report is processed like a product photo, so a PDF is the better upload | Certificates and verification |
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
| Slim the `products` table | Wait until idols, strands or sets are actually listed | [database/review.md](database/review.md), section 4.1 |
| Fold the store and the ERP into one backend | A long rewrite; not recommended before there are sales | [BACKEND_CONSOLIDATION.md](BACKEND_CONSOLIDATION.md) |

## 5. What each open item needs before work can start

For the day these are taken up. "Size" is the developer's rough estimate: small is a day or less, medium is a few
days, large is a week or more. Items are in the order the developer would take them.

| Item | Needs from the owner first | Size |
|---|---|---|
| Courier connection: tracking numbers, pincode check, delivery dates | Which courier or aggregator the shop uses, and an account with API access. The owner has not chosen a courier yet | Medium |
| Raise the workshop job in the ERP from a made-to-order order | How the shop wants it to work: who the karigar is chosen by, and when the metal is issued | Medium |
| Send newsletters to the addresses the storefront collects | What to send and how often; confirmation that the addresses were collected with consent to be mailed | Medium |
| Pay back a closed savings plan through the payment gateway | Razorpay KYC done, and a decision on whether refunds go to the original payment or to a bank account | Medium |
| Send Admin stock transfers and stock takes to the ERP | A decision on which system is the master for stock by location | Large |
| E-invoice and e-way bill | An account with an e-invoice provider (GSP) and its credentials | Medium |
| Slim the `products` table | Idols, strands or sets actually listed, so real usage decides which fields stay | Medium |
| Fold the store and the ERP into one backend | Sales that justify a rewrite of months | Large |
