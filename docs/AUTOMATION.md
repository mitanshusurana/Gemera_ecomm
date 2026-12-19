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
