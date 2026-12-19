"""API responses keep money in Decimal until FastAPI serialises it.

Several endpoints turned Decimal money into float in Python and then added the
floats up (the overdue-customer totals, the GST tax register's summary, the
production account, the analysis report totals), so a total could differ from
the sum of its rows by a fraction of a paisa and round() then rounded
half-even. Others cast a single Decimal with float() for no reason. They now
keep Decimal; FastAPI's encoder writes a Decimal as a JSON number, exactly as
it wrote the float, so the ERP UI sees the same shape.

GST / e-invoice filing payloads (GSTR-1 JSON, IRP schema) are float by design
and are not covered here.
"""

import asyncio
import json
from decimal import Decimal
from pathlib import Path
from uuid import uuid4

from fastapi.encoders import jsonable_encoder

from app.api.v1 import parties
from app.api.v1.insights import _totals
from app.api.v1.mail import _by_party
from app.api.v1.reports import gst_register_summary
from conftest import StubResult, StubSession

V1 = Path(__file__).resolve().parents[1] / "app" / "api" / "v1"


def test_fastapi_writes_decimal_money_as_a_json_number():
    # The contract the ERP UI relies on: same JSON as the old float() casts.
    assert json.dumps(jsonable_encoder({"a": Decimal("1234.50"), "b": Decimal("0.30"), "c": Decimal("100")})) == \
        '{"a": 1234.5, "b": 0.3, "c": 100}'


def test_overdue_totals_are_exact_decimal():
    rows = [{"party_id": "p1", "party_name": "A", "party_email": None, "balance": Decimal(v)} for v in ("0.10", "0.20", "1.005")]
    rows.append({"party_id": "p2", "party_name": "B", "party_email": None, "balance": "2.675"})
    groups = {g["party_id"]: g for g in _by_party(rows)}
    assert groups["p1"]["total"] == Decimal("1.31")      # 0.10 + 0.20 + 1.005 = 1.305, half-up
    assert groups["p2"]["total"] == Decimal("2.68")      # half-up; float round(2.675, 2) gives 2.67
    assert all(isinstance(g["total"], Decimal) for g in groups.values())


def test_overdue_endpoint_has_no_float_money():
    src = (V1 / "mail.py").read_text(encoding="utf-8")
    body = src.split("async def overdue_customers(")[1].split("@router.")[0]
    assert "float(" not in body


def test_gst_register_summary_is_decimal_and_nets_credit_notes_and_reversals():
    out = [
        {"material_taxable_value": Decimal("0.1"), "making_taxable_value": Decimal("0.2"), "total_tax_amount": Decimal("10.10")},
        {"material_taxable_value": Decimal("0.2"), "making_taxable_value": Decimal("0.1"), "total_tax_amount": Decimal("0.20"), "is_credit_note": True},
    ]
    itc = [
        {"cgst_itc": Decimal("1.10"), "sgst_itc": Decimal("1.10"), "igst_itc": Decimal("0")},
        {"cgst_itc": Decimal("0.10"), "sgst_itc": Decimal("0.10"), "igst_itc": None, "is_reversal": True},
        {"cgst_itc": Decimal("50"), "sgst_itc": Decimal("50"), "igst_itc": Decimal("0"), "is_ineligible": True},
    ]
    rcm = [{"total_tax": Decimal("0.30")}]
    s = gst_register_summary(out, itc, rcm)
    assert s == {
        "total_material_taxable_3pct": Decimal("0.30"),
        "total_making_taxable_5pct": Decimal("0.30"),
        "total_output_gst": Decimal("9.90"),
        "total_itc_claimed": Decimal("2.00"),
        "total_rcm_liability": Decimal("0.30"),
        "net_payable_cash": Decimal("8.20"),
    }
    # ITC above output tax: nothing payable in cash beyond the RCM
    assert gst_register_summary([], itc, rcm)["net_payable_cash"] == Decimal("0.30")


def test_analysis_totals_are_summed_in_decimal():
    rows = [{"total": 0.1, "gst": 0.005}, {"total": 0.2, "gst": None}]
    t = _totals(rows, ("total", "gst"))
    assert t == {"total": Decimal("0.30"), "gst": Decimal("0.01")}


def test_production_account_totals_have_no_float_sums():
    src = (V1 / "reports.py").read_text(encoding="utf-8")
    assert "sum(float(" not in src


def test_sales_invoice_summary_keeps_decimal():
    src = (V1 / "sales.py").read_text(encoding="utf-8")
    summary = src.split('"tax_summary": {', 1)[1].split("},", 1)[0]
    assert "float(" not in summary
    assert '"fc_grand_total": fc_grand_total,' in src


def test_web_receipt_amount_is_not_cast_to_float():
    src = (V1 / "integrations.py").read_text(encoding="utf-8")
    assert "amount=float(" not in src


def test_party_outstanding_balance_is_decimal():
    session = StubSession([
        StubResult([{"id": uuid4(), "name": "A", "account_id": uuid4()}]),
        StubResult([{"balance": Decimal("1234.5")}]),
    ])
    out = asyncio.run(parties.get_party(uuid4(), db=session, current_user={"company_id": str(uuid4())}))
    assert out["outstanding_balance"] == Decimal("1234.50")
    assert isinstance(out["outstanding_balance"], Decimal)
