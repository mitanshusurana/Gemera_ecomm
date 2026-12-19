"""Every lookup of a party by id is scoped to the caller's company.

sales.create_sales_invoice fell back to ``SELECT account_id FROM parties WHERE
id = :cid`` without a company filter (the parameter named ``cid`` even held
the party id), so the fallback could read another tenant's ledger account.
"""

import re
from pathlib import Path

APP = Path(__file__).resolve().parents[1] / "app"
LOOKUP = re.compile(r"FROM\s+caratloop\.parties\s+WHERE\s+id\s*=", re.I)


def test_party_by_id_lookups_filter_on_company():
    offenders = []
    for f in sorted(APP.rglob("*.py")):
        for n, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
            if LOOKUP.search(line) and "company_id" not in line:
                offenders.append(f"{f.relative_to(APP)}:{n}")
    assert not offenders, offenders
