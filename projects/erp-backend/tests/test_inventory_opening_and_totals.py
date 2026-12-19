"""Stock items: Decimal inputs, valued opening stock behind the lock date, exact totals.

POST /inventory/items with an opening quantity wrote the stock row with
amount 0 (opening stock valued at nothing) on CURRENT_DATE without asking
whether the books were locked. The batch opening-stock endpoint read
``payload.entry_date``, a field the request does not have, so every call failed
with a 500. The item ledger's running balance started at float 0.0 and added
Decimal quantities (TypeError), and the stock register summed its totals in
float.
"""

import asyncio
import json
from datetime import date, timedelta
from decimal import Decimal
from types import SimpleNamespace
from uuid import uuid4

import pytest
from fastapi import HTTPException
from pydantic import ValidationError

from app.api.v1 import inventory
from app.api.v1.inventory import (
    BatchOpeningStockRequest,
    CreateItemRequest,
    UpdateItemRequest,
    opening_stock_value,
    stock_register_totals,
)
from conftest import StubResult

REQUEST = SimpleNamespace(client=SimpleNamespace(host="127.0.0.1"))
USER = {"id": uuid4(), "company_id": str(uuid4()), "session_id": "0"}


class InventorySession:
    def __init__(self, *, locked_until=None, ledger_rows=None):
        today = date.today()
        self.years = [{
            "id": uuid4(), "year_label": "FY", "start_date": today - timedelta(days=200),
            "end_date": today + timedelta(days=200), "is_active": True, "is_locked": False,
            "is_closed": False, "books_locked_until": locked_until,
        }]
        self.ledger_rows = ledger_rows or []
        self.stock_rows = []
        self.material_inserts = 0
        self.commits = 0
        self.rollbacks = 0

    async def execute(self, statement, params=None):
        sql = " ".join(str(statement).split())
        if "FROM caratloop.fiscal_years WHERE company_id" in sql and "books_locked_until" in sql:
            return StubResult(self.years)
        if "INSERT INTO caratloop.materials" in sql:
            self.material_inserts += 1
            return StubResult([{"id": uuid4()}])
        if "INSERT INTO caratloop.stock_ledger_entries" in sql:
            self.stock_rows.append(params)
            return StubResult()
        if "FROM caratloop.fiscal_years" in sql:
            return StubResult([{"id": self.years[0]["id"], "year_label": "FY"}])
        if "FROM caratloop.materials m" in sql and "uom.code AS uom_code" in sql:
            return StubResult([{"id": uuid4(), "code": "G", "name": "Gold", "uom_code": "gm"}])
        if "FROM caratloop.stock_ledger_entries sle" in sql:
            return StubResult(self.ledger_rows)
        if "SELECT id FROM" in sql:
            return StubResult([{"id": uuid4()}])
        return StubResult()

    async def commit(self):
        self.commits += 1

    async def rollback(self):
        self.rollbacks += 1


def _create(session, **body):
    payload = CreateItemRequest.model_validate_json(json.dumps({"code": "G22", "name": "22K Gold", **body}))
    return asyncio.run(inventory.create_item(payload, REQUEST, db=session, current_user=USER))


def test_item_request_is_decimal_and_parses_ui_json():
    p = CreateItemRequest.model_validate_json(
        '{"code": "G", "name": "Gold", "gst_tax_rate": 3, "opening_qty": "12.34567", "opening_rate": 6123.45}'
    )
    assert p.gst_tax_rate == Decimal("3") and isinstance(p.making_gst_rate, Decimal)
    assert p.opening_qty == Decimal("12.3457")      # NUMERIC(14,4), half-up
    assert p.opening_rate == Decimal("6123.4500")
    assert CreateItemRequest(code="G", name="Gold").opening_rate is None
    assert UpdateItemRequest(gst_tax_rate="0.25").gst_tax_rate == Decimal("0.25")


@pytest.mark.parametrize("bad", [{"opening_qty": -1}, {"opening_rate": -5}, {"gst_tax_rate": 101}])
def test_bad_item_values_are_refused(bad):
    with pytest.raises(ValidationError):
        CreateItemRequest(code="G", name="Gold", **bad)


def test_opening_stock_is_valued_at_the_opening_rate():
    session = InventorySession()
    out = _create(session, opening_qty=10.5, opening_rate="6123.455")
    assert out["status"] == "success"
    (row,) = session.stock_rows
    assert row["qty"] == Decimal("10.5000")
    assert row["rate"] == Decimal("6123.4550")
    assert row["amt"] == Decimal("64296.28")        # 64296.2775, half-up to the paisa
    assert row["edate"] == date.today()


def test_opening_stock_without_a_rate_is_still_recorded_at_zero():
    session = InventorySession()
    _create(session, opening_qty=1)
    assert session.stock_rows[0]["amt"] == Decimal("0.00")


def test_opening_stock_inside_the_lock_date_is_refused_before_anything_is_written():
    session = InventorySession(locked_until=date.today())
    with pytest.raises(HTTPException) as exc:
        _create(session, opening_qty=5, opening_rate=100)
    assert exc.value.status_code == 423
    assert session.material_inserts == 0 and not session.stock_rows and session.commits == 0


def test_item_without_opening_stock_ignores_the_lock_date():
    session = InventorySession(locked_until=date.today())
    assert _create(session)["status"] == "success"
    assert session.material_inserts == 1 and not session.stock_rows


def test_batch_opening_stock_checks_each_rows_date_and_values_to_the_paisa():
    session = InventorySession()
    payload = BatchOpeningStockRequest.model_validate_json(json.dumps({"items": [
        {"material_id": str(uuid4()), "quantity": "3", "rate": 0.1},
        {"material_id": str(uuid4()), "quantity": 0, "rate": 5},
    ]}))
    out = asyncio.run(inventory.record_opening_stock(payload, REQUEST, db=session, current_user=USER))
    assert out == {"status": "success", "inserted_count": 1}
    assert session.stock_rows[0]["amt"] == Decimal("0.30")

    locked = InventorySession(locked_until=date.today() - timedelta(days=1))
    old = BatchOpeningStockRequest(items=[{"material_id": uuid4(), "quantity": 1, "entry_date": date.today() - timedelta(days=5)}])
    with pytest.raises(HTTPException) as exc:
        asyncio.run(inventory.record_opening_stock(old, REQUEST, db=locked, current_user=USER))
    assert exc.value.status_code == 423 and not locked.stock_rows


def test_item_ledger_running_balance_is_decimal():
    rows = [
        {"quantity": Decimal("10.1000"), "direction": "I"},
        {"quantity": Decimal("0.2000"), "direction": "I"},
        {"quantity": Decimal("3.0500"), "direction": "O"},
    ]
    out = asyncio.run(inventory.get_item_ledger(uuid4(), db=InventorySession(ledger_rows=rows), current_user=USER))
    assert [e["running_balance"] for e in out["entries"]] == [Decimal("10.1000"), Decimal("10.3000"), Decimal("7.2500")]
    assert out["closing_stock"] == Decimal("7.2500")


def test_stock_register_totals_are_exact():
    rows = [{"stock_value": Decimal("0.1"), "closing_weight_gm": Decimal("1.1"), "category": "Gold"},
            {"stock_value": Decimal("0.2"), "closing_weight_gm": Decimal("2.2"), "category": "Gold"},
            {"stock_value": None, "closing_weight_gm": Decimal("9"), "category": "Silver"}]
    assert stock_register_totals(rows) == (Decimal("0.30"), Decimal("3.3000"))
    assert opening_stock_value("0.005", "1") == Decimal("0.01")
