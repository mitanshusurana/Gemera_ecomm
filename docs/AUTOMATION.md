# Automated teams

Caratloop is run by a small number of people, so recurring engineering, marketing, conversion and operations work is
done by scheduled Claude Code cloud sessions. Each "team" is a scheduled task that starts a fresh session on this
repository, does one focused piece of work, and opens a pull request. Times are IST (Asia/Kolkata).

| Team | When | Output |
|---|---|---|
| Engineering hygiene | Mondays 01:41 | One PR: a failing test, a dependency or security update, dead code, or a docs fix |
| Marketing & SEO | Tuesdays and Fridays 02:44 | One PR: storefront content, SEO metadata, structured data, a campaign or landing page |
| Sales funnel / CRO | Wednesdays 03:45 | One PR: a conversion fix on the home, listing, product, cart or checkout pages |
| Ops & business report | Mondays 06:42 | A report sent to the owner's phone; never committed (see below) |
| Catalogue from photos | Daily 07:17 | Drafts photographed in the admin get a name, description and tags, then are published when complete |
| Post of the day | Daily 08:13 | One product chosen, captions queued for Instagram, Facebook and WhatsApp status |
| Lead scout | Daily 09:11 | Up to 8 new business buyers added to Leads, each with a ready first message |

The last three work **inside the running shop** through the store API (see "Photo to sale" below); the first four
work on this repository.

The scheduled tasks are managed from the Claude app (scheduled tasks list). Change a team's prompt or schedule there,
and update this table to match.

## Rules every team follows

1. **One small PR per run**, on a new `claude/<team>-<date>` branch off `main`, titled `<Team>: <what changed>`.
   If nothing is worth changing, open no PR and say so in the run summary.
2. **Checks before the PR**, from `AGENTS.md`: storefront `tsc`, the production build, the admin build when the
   admin changed, and `python -m pytest -q` in `projects/erp-backend` when the ERP backend changed.
3. **Auto-merge when green.** The PR asks GitHub to merge it once the required checks in `.github/workflows/pr-checks.yml`
   pass. A PR that touches any of the paths below is **never** set to auto-merge; it is labelled `needs-owner` and
   left for a person:
   - payments and refunds (Razorpay code, webhook handling, gift cards, Treasure redemption);
   - ledger postings, GST/TDS/TCS computation, e-invoice;
   - database migrations (`projects/erp-backend/migrations/`) or Hibernate entities;
   - `deploy/`, `docker/`, `.github/workflows/`, `.env*.example`;
   - prices, tax rates, legal pages (terms, privacy, policies), and any claim about certification, purity or hallmarking.
4. **The repository is public.** Never commit secrets, customer data, order data, sales figures or stock levels.
   Business numbers go only in the run summary and the push notification.
5. **Brand and design.** Follow `DESIGN.md` and `AGENTS.md`: gold `#D4AF37` as the only action colour, pill buttons,
   no gradients or card shadows. Copy is plain, warm and specific; no invented reviews, awards, discounts, stock counts
   or urgency ("only 2 left") that the data does not support.
6. **Audience.** Caratloop is a Jaipur gems and jewellery business (GST registered in Rajasthan) selling across
   India. Campaigns follow the national and Rajasthan calendar (Makar Sankranti, Valentine's, Holi, Gangaur,
   Akshaya Tritiya, Teej, Raksha Bandhan, Navratri, Karva Chauth, Dhanteras, Diwali, the wedding seasons).

## Photo to sale

The only manual step is the photograph.

1. **Capture.** Staff open Admin → Products → Quick add (the page is titled "Quick capture"), take the photo, pick
   the category and type the facts only a person can know: price or unit price, the main weight, stock and an
   internal note. Purity and metal-rate pricing are entered later on the full product form. The piece is saved as
   a draft, invisible to customers.
2. **List.** *Catalogue from photos* reads each draft through the API, looks at the photo, and writes the name,
   description, SEO text, colours, style and occasion tags. It never invents weight, purity, carat, certification or
   price. When nothing required is missing it publishes; otherwise it leaves a note on the draft naming what is missing.
3. **Sell everywhere.** A published piece is at once on the storefront, in the sitemap, and in the Google Merchant
   Center and Meta catalogue feeds (Instagram and Facebook shops, WhatsApp catalogue), which those channels fetch
   on their own.
4. **Promote.** *Post of the day* picks an in-stock piece not featured in the last 30 days and queues an Instagram
   post, a Facebook post and a WhatsApp status line in Admin → Social. The API publishes approved Instagram and
   Facebook posts itself (`SocialPublishJob`, every five minutes). Whether the team's posts need a person's approval
   is the `socialAutoPublish` setting (`true` publishes without review).
5. **Find buyers.** *Lead scout* adds jewellers, designers, wholesalers and exporters who publicly list business
   contacts to Admin → Leads, de-duplicated, each with a first message. Custom-design inquiries from the storefront
   land there too. Staff press WhatsApp or E-mail on a lead, send the message themselves, and move it along
   NEW → CONTACTED → REPLIED → QUALIFIED → QUOTED → WON / LOST. Cold messages are never sent automatically:
   WhatsApp forbids unsolicited business messages and it protects the number.
6. **Close.** Orders, invoices, ERP books, notifications, loyalty and reports already run on their own.

### What the shop-side teams need

| Need | Where |
|---|---|
| `AUTOMATION_API_KEY` (32+ characters) | `.env.backend` on the core VM; `deploy/bootstrap.sh` generates it on a new VM |
| The same key as a network secret, header `X-Automation-Key`, host = the API host | The cloud environment's settings |
| The API host on the environment's network allowlist | The cloud environment's settings |
| `META_SOCIAL_ACCESS_TOKEN` and `META_INSTAGRAM_USER_ID` / `META_FACEBOOK_PAGE_ID` | `.env.backend`, for automatic posting |

The automation key may read and edit products, read orders and the dashboard, and manage leads and the social
queue. It cannot refund, change settings, read customers' personal data, manage staff, delete leads, or touch the ERP.

## Setting up GitHub for auto-merge

Auto-merge needs two repository settings that only an owner can change:

1. Settings → General → Pull Requests → **Allow auto-merge**.
2. Settings → Branches (or Rulesets) → `main` → **Require status checks to pass** and select the jobs of
   `PR checks` (`erp-backend-tests`, the three `tsc` jobs, `backend-image`, and the two `image` jobs).

Without (2), GitHub would merge an auto-merge PR without waiting for CI. Without (1), the teams' PRs stay open for
a person to merge.

## What the Ops team needs

The weekly report reads the store API's admin endpoints and the ERP. A cloud session can reach them only once:

- the environment's network allowlist includes the API and ERP host names, and
- a read-only credential for each is saved as a network secret on the environment (never in the repository).

Until then the Ops team reports on what it can see from the repository (CI health, open PRs, `docs/BUSINESS_GAPS.md`)
and states what access is missing.
