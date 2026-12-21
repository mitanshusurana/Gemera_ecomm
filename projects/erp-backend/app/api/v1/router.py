"""
Caratloop ERP — API Router v1
"""
from fastapi import APIRouter
from app.api.v1 import auth, inventory, production, sales, gst, accounting, reports
from app.api.v1 import parties, ledger, vouchers, banking, books, purchases
from app.api.v1 import job_work
from app.api.v1 import approval_memos
from app.api.v1 import integrations

api_router = APIRouter()

api_router.include_router(auth.router,        prefix="",           tags=["Authentication"])
api_router.include_router(inventory.router,   prefix="/inventory", tags=["Inventory [CGST-R56-2]"])
api_router.include_router(production.router,  prefix="",           tags=["Manufacturing [CGST-R56-12]"])
api_router.include_router(sales.router,       prefix="/sales",     tags=["Sales [CGST-R56-4]"])
api_router.include_router(gst.router,         prefix="/gst",       tags=["GST Compliance [CGST-R56-4]"])
api_router.include_router(accounting.router,  prefix="/accounting",tags=["Accounting [S44AA]"])
api_router.include_router(reports.router,     prefix="/reports",   tags=["Reports & Compliance"])
api_router.include_router(parties.router,     prefix="/parties",   tags=["Party Master"])
api_router.include_router(ledger.router,      prefix="/ledger",    tags=["Ledger & Outstanding"])
api_router.include_router(vouchers.router,    prefix="/vouchers",  tags=["Vouchers"])
api_router.include_router(banking.router,     prefix="/banking",   tags=["Banking & BRS"])
api_router.include_router(books.router,       prefix="/books",     tags=["Books of Accounts"])
api_router.include_router(purchases.router,   prefix="/purchases", tags=["Purchases"])
api_router.include_router(job_work.router,    prefix="",           tags=["Job Work [CGST s.143]"])
api_router.include_router(integrations.router, prefix="/integrations", tags=["Integrations"])
api_router.include_router(approval_memos.router, prefix="", tags=["Approval Memos (Jangad)"])
from app.api.v1 import einvoice  # noqa: E402  (kept beside its include so the two land together)
api_router.include_router(einvoice.router,   prefix="/gst",       tags=["e-Invoice & e-Way Bill [Rule 48(4), Rule 138]"])
from app.api.v1 import users  # noqa: E402  (user management; owner/admin only)
api_router.include_router(users.router,       prefix="",           tags=["Users"])
from app.api.v1 import fiscal_years, gstr2b  # noqa: E402  (period lock / year-end; GSTR-2B under /gst)
api_router.include_router(fiscal_years.router, prefix="/fiscal-years", tags=["Fiscal Years"])
api_router.include_router(gstr2b.router,      prefix="/gst",       tags=["GSTR-2B Reconciliation [s.16(2)(aa)]"])
from app.api.v1 import lots, locations  # noqa: E402  (gemstone lots; stock locations and transfers)
api_router.include_router(lots.router,        prefix="/lots",      tags=["Gemstone Lots [CGST-R56-2]"])
api_router.include_router(locations.router,   prefix="/stock-locations", tags=["Stock Locations & Transfers [CGST-R56-2]"])
from app.api.v1 import company, bank_accounts, settings_view  # noqa: E402  (company master; bank & cash ledgers; runtime view)
api_router.include_router(company.router,     prefix="",           tags=["Company Settings"])
api_router.include_router(bank_accounts.router, prefix="/accounting", tags=["Bank & Cash Accounts"])
api_router.include_router(settings_view.router, prefix="",         tags=["Settings"])
from app.api.v1 import insights  # noqa: E402  (business overview, analysis reports, global search)
api_router.include_router(insights.router,        prefix="/reports", tags=["Business Overview & Analysis"])
api_router.include_router(insights.search_router, prefix="",         tags=["Search"])
from app.api.v1 import expenses  # noqa: E402  (running costs paid from cash or bank)
api_router.include_router(expenses.router,    prefix="/expenses",  tags=["Expenses"])
from app.api.v1 import orders  # noqa: E402  (quotes, sales orders, purchase orders)
api_router.include_router(orders.router,      prefix="/orders",    tags=["Quotes & Orders"])
from app.api.v1 import recurring  # noqa: E402  (recurring expenses, bills and invoices)
api_router.include_router(recurring.router,   prefix="/recurring", tags=["Recurring Documents"])
from app.api.v1 import mail  # noqa: E402  (e-mailing invoices, quotes, statements, reminders)
api_router.include_router(mail.router,        prefix="/mail",      tags=["E-mail"])
from app.api.v1 import controls  # noqa: E402  (lock date, budgets, bank rules)
api_router.include_router(controls.router,    prefix="/controls",  tags=["Accountant's Controls"])
from app.api.v1 import attachments  # noqa: E402  (stored bill scans)
api_router.include_router(attachments.router, prefix="",          tags=["Attachments"])
