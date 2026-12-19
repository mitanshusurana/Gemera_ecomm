"""Purchase request fields are Decimal, and a bill posted from them balances.

PurchaseLineRequest carried rate, making charges, GST rate, quantity and
weights as float, and TdsOverride.rate_pct likewise. The arithmetic went
through to_decimal(str(float)), so 0.1 survived, but anything the UI sent with
more places than a float carries, or a sum built before the boundary, did not.
These tests pin the request contract (JSON numbers and numeric strings both
parse; values land on the columns' scale) and drive the real posting routine
against a stub session to check the journal it writes balances.
"""

import asyncio
import json
from datetime import date
from decimal import Decimal
from uuid import uuid4

import pytest
from pydantic import ValidationError

from app.api.v1 import purchases
from app.api.v1.parties import CreatePartyRequest, UpdatePartyRequest
from app.api.v1.purchases import (
    CreatePurchaseInvoiceRequest,
    PurchaseLineRequest,
    TdsOverride,
    _line_values,
    _post_purchase,
)
from conftest import StubResult


def _line(**kw):
    base = {"material_id": "GOLD-22K", "rate": 5000}
    base.update(kw)
    return PurchaseLineRequest(**base)


def test_ui_json_numbers_and_numeric_strings_parse_to_decimal():
    body = {
        "material_id": "GOLD-22K", "quantity": 1, "gross_weight": "10.5", "net_weight": 10.25,
        "purity": "0.916", "rate": 6123.45, "making_charges": "1500.10", "gst_rate": 3,
    }
    ln = PurchaseLineRequest.model_validate_json(json.dumps(body))
    for field in ("quantity", "gross_weight", "net_weight", "purity", "rate", "making_charges", "gst_rate"):
        assert isinstance(getattr(ln, field), Decimal), field
    assert ln.net_weight == Decimal("10.2500")
    assert ln.rate == Decimal("6123.4500")
    assert ln.making_charges == Decimal("1500.10")
    assert ln.gst_rate == Decimal("3")


def test_rates_and_weights_go_to_four_places_and_money_to_the_paisa_half_up():
    ln = _line(rate="5880.00045", net_weight="8.70205", making_charges="0.125")
    assert ln.rate == Decimal("5880.0005")       # NUMERIC(14,4), half-up
    assert ln.net_weight == Decimal("8.7021")    # NUMERIC(10,4), half-up
    assert ln.making_charges == Decimal("0.13")  # money, half-up (banker's would give 0.12)


def test_line_value_is_exact_decimal():
    mat, total = _line_values(_line(quantity="3", rate="0.1", making_charges="0.2"))
    assert (mat, total) == (Decimal("0.30"), Decimal("0.50"))
    mat, total = _line_values(_line(net_weight="8.7020", rate="5880.0005"))
    assert mat == Decimal("51167.76")


@pytest.mark.parametrize("bad", [
    {"rate": -1}, {"making_charges": -0.01}, {"gst_rate": 101}, {"gst_rate": -3}, {"rate": "abc"},
])
def test_bad_line_values_are_refused(bad):
    with pytest.raises(ValidationError):
        _line(**bad)


def test_gst_rate_may_be_omitted_for_the_item_master_lookup():
    assert _line(gst_rate=None).gst_rate is None


def test_tds_override_rate_is_decimal_and_bounded():
    assert TdsOverride(section="194J", rate_pct=0.1).rate_pct == Decimal("0.1")
    assert TdsOverride.model_validate_json('{"section": "194C", "rate_pct": "2"}').rate_pct == Decimal("2")
    for bad in (-1, 100.5):
        with pytest.raises(ValidationError):
            TdsOverride(section="194J", rate_pct=bad)


def test_party_lower_deduction_pct_is_decimal_and_bounded():
    p = CreatePartyRequest.model_validate_json(json.dumps({"party_type": "Supplier", "name": "A", "lower_deduction_pct": 0.75}))
    assert p.lower_deduction_pct == Decimal("0.75")
    assert CreatePartyRequest(party_type="Supplier", name="A").lower_deduction_pct is None
    assert UpdatePartyRequest(lower_deduction_pct="1.5").lower_deduction_pct == Decimal("1.5")
    for bad in (-1, 101):
        with pytest.raises(ValidationError):
            UpdatePartyRequest(lower_deduction_pct=bad)


def test_internal_callers_no_longer_build_lines_from_float():
    from pathlib import Path

    root = Path(purchases.__file__).resolve().parent
    for name in ("gstr2b.py", "integrations.py", "job_work.py"):
        src = (root / name).read_text(encoding="utf-8")
        at = src.index("PurchaseLineRequest(")
        call = src[at:src.index("hsn_code", at)]
        assert "float(" not in call and "0.0" not in call, name


# ─── posting against a stub session ─────────────────────────────────────────


class PostingSession:
    """Answers the queries _post_purchase makes and records the journal it writes."""

    def __init__(self, state_code="08"):
        self.state_code = state_code
        self.legs = []          # (dr, cr)
        self.stock_rows = []
        self.lines = []
        self.header = None

    async def execute(self, statement, params=None):
        sql = " ".join(str(statement).split())
        params = params or {}
        if "FROM caratloop.companies" in sql and "state_code" in sql:
            return StubResult([{"state_code": self.state_code}])
        if sql.startswith("SELECT gst_tax_rate FROM caratloop.materials"):
            return StubResult([{"gst_tax_rate": Decimal("3.00")}])
        if "FROM caratloop.materials" in sql and "stock_account_id" in sql:
            return StubResult([{"id": uuid4(), "uom_id": uuid4(), "stock_account_id": uuid4(), "category": "Gold"}])
        if "INSERT INTO caratloop.purchase_invoices" in sql:
            self.header = params
            return StubResult([{"id": uuid4()}])
        if "FROM caratloop.stock_locations" in sql or "FROM caratloop.units_of_measure" in sql:
            return StubResult([{"id": uuid4()}])
        if "INSERT INTO caratloop.purchase_invoice_lines" in sql:
            self.lines.append(params)
            return StubResult()
        if "INSERT INTO caratloop.stock_ledger_entries" in sql:
            self.stock_rows.append(params)
            return StubResult()
        if sql.startswith("SELECT 'PUR/'"):
            return StubResult([{"no": "PUR/2026-27/00001"}])
        if "INSERT INTO caratloop.journal_entries" in sql:
            return StubResult([{"id": 41}])
        if "FROM caratloop.accounts WHERE code" in sql:
            return StubResult([{"id": uuid4()}])
        if "INSERT INTO caratloop.journal_entry_lines" in sql:
            self.legs.append((Decimal(str(params.get("dr", 0))), Decimal(str(params.get("cr", 0)))))
            return StubResult()
        if "FROM caratloop.journal_entry_lines" in sql and "SUM(dr_amount)" in sql:
            return StubResult([{
                "line_count": len(self.legs),
                "total_dr": sum((d for d, _ in self.legs), Decimal("0")),
                "total_cr": sum((c for _, c in self.legs), Decimal("0")),
            }])
        return StubResult()


SUPPLIER = {"id": uuid4(), "name": "Jaipur Bullion", "gstin": "08AABCU9603R1ZV", "state_code": "08",
            "account_id": uuid4(), "tds_applicable": False}


def _post(payload, session):
    return asyncio.run(_post_purchase(
        session, company_id=str(uuid4()), user_id=str(uuid4()),
        fy={"id": uuid4(), "year_label": "2026-27"}, payload=payload, supplier=SUPPLIER, bill_no="PI/2026-27/00001",
    ))


def _payload(lines, **kw):
    return CreatePurchaseInvoiceRequest.model_validate_json(json.dumps({
        "supplier_id": str(SUPPLIER["id"]), "invoice_date": "2026-11-02", "place_of_supply": "08",
        "items": lines, **kw,
    }))


def test_posted_bill_from_ui_json_balances_to_the_paisa():
    session = PostingSession()
    out = _post(_payload([
        {"material_id": "GOLD-22K", "net_weight": 8.702, "rate": "5880.0005", "making_charges": 1234.565, "gst_rate": 3},
        {"material_id": "RUBY", "quantity": 3, "rate": 0.1, "making_charges": "0.2", "gst_rate": "0.25"},
    ]), session)
    dr = sum((d for d, _ in session.legs), Decimal("0"))
    cr = sum((c for _, c in session.legs), Decimal("0"))
    assert dr == cr == out["grand_total"]
    # every amount the journal saw is already a paisa figure, not a float
    assert all(isinstance(v, Decimal) and v == v.quantize(Decimal("0.01")) for leg in session.legs for v in leg)
    assert session.stock_rows[0]["amt"] == Decimal("51167.76")
    assert session.lines[0]["rate"] == Decimal("5880.0005")
    assert all(isinstance(row["gst_rate"], Decimal) for row in session.lines)


def test_tds_override_rate_reaches_the_bill_as_decimal_and_the_entry_balances():
    session = PostingSession()
    out = _post(_payload(
        [{"material_id": "GOLD-22K", "quantity": 1, "rate": "100000", "gst_rate": 3}],
        tds_override={"section": "194J", "rate_pct": "0.1"},
    ), session)
    assert session.header["tds_rate"] == Decimal("0.1")
    assert session.header["tds_amount"] == Decimal("100.00")
    dr = sum((d for d, _ in session.legs), Decimal("0"))
    cr = sum((c for _, c in session.legs), Decimal("0"))
    assert dr == cr == out["grand_total"] == Decimal("103000.00")
