"""
Caratloop ERP — Inventory API
[CGST Rule 56(2)] Stock Register for Manufacturers
"""
import logging
from typing import Optional, List
from datetime import date
from uuid import UUID
from fastapi import APIRouter, Depends, HTTPException, Request
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import text
from decimal import ROUND_HALF_UP, Decimal

from pydantic import BaseModel, Field, field_validator

from app.core.database import get_db, set_audit_context
from app.core.money import round_money, to_decimal
from app.core.roles import CAN_AMEND, CAN_MOVE_STOCK, require
from app.core.pagination import Page, paginate
from app.core.security import get_current_user
from app.core.tenancy import resolve_fiscal_year, resolve_stock_location, resolve_uom
from app.core.periods import assert_period_open

logger = logging.getLogger(__name__)

router = APIRouter()

_FOUR_PLACES = Decimal("0.0001")


def opening_stock_value(quantity, rate) -> Decimal:
    """Value of an opening quantity at a per-unit rate, to the paisa (half-up)."""
    return round_money(to_decimal(quantity) * to_decimal(rate))


def stock_register_totals(rows) -> tuple[Decimal, Decimal]:
    """(total stock value to the paisa, total gold weight in grams), in Decimal.

    These were summed as float, so a register of Decimal rows came back with a
    total like 1234.5600000000002.
    """
    value = sum((to_decimal(r.get("stock_value") or 0) for r in rows), Decimal("0"))
    gold = sum(
        (to_decimal(r.get("closing_weight_gm") or 0) for r in rows if r.get("category") == "Gold"),
        Decimal("0"),
    )
    return round_money(value), gold.quantize(_FOUR_PLACES, rounding=ROUND_HALF_UP)

class CreateItemRequest(BaseModel):
    code: str
    name: str
    category: str = "Gold"
    uom: str = "gm"
    hsn_code: str = "71131910"
    gst_tax_rate: Decimal = Field(default=Decimal("3.00"), ge=0, le=100)
    making_gst_rate: Decimal = Field(default=Decimal("5.00"), ge=0, le=100)
    # No default. "916 BIS" asserted a BIS hallmark at 22-karat fineness on
    # every item nobody had said anything about, and it was written to the
    # materials master and read back by the CGST Rule 56(2) stock register.
    # A hallmark is a fact about a specific piece, stated by whoever assayed it.
    purity_standard: Optional[str] = None
    opening_qty: Decimal = Field(default=Decimal("0"), ge=0)
    # Cost per unit of the opening quantity. The opening row used to be
    # written with amount 0, so the stock register valued opening stock at
    # nothing and the weighted rate of every later receipt was understated.
    opening_rate: Optional[Decimal] = Field(default=None, ge=0)
    # Category "Service": an expense bought on a bill (rent, electricity,
    # professional fees, making charges). Never stocked; a purchase line
    # debits this ledger account, and the GST on the bill reaches the ITC
    # register like any other purchase. hsn_code then holds the SAC.
    expense_account_id: Optional[UUID] = None
    reason: str = "Stock item creation"

    @field_validator("opening_qty", "opening_rate", mode="after")
    @classmethod
    def _four_places(cls, v):
        # NUMERIC(14,4) for both stock_ledger_entries.quantity and .rate.
        return v.quantize(_FOUR_PLACES, rounding=ROUND_HALF_UP) if v is not None else v

class UpdateItemRequest(BaseModel):
    name: Optional[str] = None
    category: Optional[str] = None
    hsn_code: Optional[str] = None
    gst_tax_rate: Optional[Decimal] = Field(default=None, ge=0, le=100)
    expense_account_id: Optional[UUID] = None
    reason: str = "Stock item update"


@router.get("/stock-register")
async def get_stock_register(
    as_of_date: Optional[date] = None,
    category: Optional[str] = None,
    location_id: Optional[UUID] = None,
    db: AsyncSession = Depends(get_db),
    current_user: dict = Depends(get_current_user),
):
    """
    [CGST Rule 56(2)] Commodity-wise Stock Register.

    Optionally for one stock location. The aggregate is scoped to the caller's
    company: it used to sum every tenant's movements for a material id, which
    is harmless only while material ids never collide and is wrong in
    principle for separate books.
    """
    if not as_of_date:
        as_of_date = date.today()

    query = """
        WITH stock_agg AS (
            SELECT
                material_id,
                COALESCE(SUM(CASE WHEN direction = 'I' THEN quantity ELSE 0 END), 0) AS inward_qty,
                COALESCE(SUM(CASE WHEN direction = 'O' THEN quantity ELSE 0 END), 0) AS outward_qty,
                COALESCE(SUM(CASE WHEN direction = 'I' THEN quantity ELSE -quantity END), 0) AS current_stock,
                COALESCE(SUM(CASE WHEN direction = 'I' THEN COALESCE(net_weight, quantity) ELSE -COALESCE(net_weight, quantity) END), 0) AS closing_weight_gm,
                CASE
                    WHEN SUM(CASE WHEN direction = 'I' THEN quantity ELSE 0 END) > 0
                    THEN SUM(CASE WHEN direction = 'I' THEN amount ELSE 0 END) / SUM(CASE WHEN direction = 'I' THEN quantity ELSE 0 END)
                    ELSE 0
                END AS standard_rate
            FROM caratloop.stock_ledger_entries
            WHERE company_id = :cid AND entry_date <= :as_of_date
              AND (CAST(:loc AS UUID) IS NULL OR location_id = CAST(:loc AS UUID))
            GROUP BY material_id
        )
        SELECT
            m.id,
            m.code AS material_code,
            m.name AS material_name,
            m.name,
            m.code,
            m.category,
            m.category AS group_name,
            m.hsn_code,
            m.gst_tax_rate,
            m.purity_standard,
            uom.code AS uom,
            uom.code AS unit,
            COALESCE(sa.inward_qty, 0) AS inward_qty,
            COALESCE(sa.outward_qty, 0) AS outward_qty,
            COALESCE(sa.current_stock, 0) AS current_stock,
            COALESCE(sa.closing_weight_gm, 0) AS closing_weight_gm,
            COALESCE(sa.standard_rate, 0) AS standard_rate,
            COALESCE(sa.current_stock, 0) * COALESCE(sa.standard_rate, 0) AS stock_value
        FROM caratloop.materials m
        JOIN caratloop.units_of_measure uom ON uom.id = m.uom_id
        LEFT JOIN stock_agg sa ON sa.material_id = m.id
        WHERE m.company_id = :cid AND m.is_active = TRUE
    """
    params = {
        "cid": current_user["company_id"],
        "as_of_date": as_of_date,
        "loc": str(location_id) if location_id else None,
    }
    if category:
        query += " AND m.category = :category"
        params["category"] = category
    query += " ORDER BY m.category, m.name"

    try:
        result = await db.execute(text(query), params)
        rows = [dict(r) for r in result.mappings().all()]
    except HTTPException:
        # Deliberate 4xx responses (validation, authorisation,
        # insufficient stock, unbalanced entry) must not be
        # rewritten as a 500.
        await db.rollback()
        raise
    except Exception as e:
        logger.exception("Stock register query error")
        raise HTTPException(
            status_code=500,
            detail="Stock register query error. The operation was rolled back and nothing was saved.",
        ) from e

    total_stock_value, total_gold_weight = stock_register_totals(rows)

    return {
        "as_of_date": str(as_of_date),
        "location_id": str(location_id) if location_id else None,
        "cgst_rule": "56(2)",
        "register_type": "Commodity-wise Stock Register",
        "items": rows,
        "stock": rows,
        "total_stock_value": total_stock_value,
        "total_gold_weight_gm": total_gold_weight,
    }


@router.get("/items")
@router.get("/materials")
async def list_materials(
    category: Optional[str] = None,
    location_id: Optional[UUID] = None,
    page: Page = Depends(paginate),
    db: AsyncSession = Depends(get_db),
    current_user: dict = Depends(get_current_user),
):
    """List all material master records, with the balance on hand.

    ``location_id`` narrows the balance to one stock location; the list of
    materials is the same either way.
    """
    query = """
        SELECT m.id, m.code, m.name, m.category, m.hsn_code,
               m.purity_standard, uom.code AS uom, m.gst_tax_rate,
               COALESCE((
                    SELECT SUM(CASE WHEN direction = 'I' THEN quantity ELSE -quantity END)
                    FROM caratloop.stock_ledger_entries
                    WHERE material_id = m.id AND company_id = m.company_id
                      AND (CAST(:loc AS UUID) IS NULL OR location_id = CAST(:loc AS UUID))
               ), 0) AS current_stock
        FROM caratloop.materials m
        JOIN caratloop.units_of_measure uom ON uom.id = m.uom_id
        WHERE m.company_id = :cid AND m.is_active = TRUE
    """
    params = {"cid": current_user["company_id"], "loc": str(location_id) if location_id else None}
    if category:
        query += " AND m.category = :cat"
        params["cat"] = category
    query += " ORDER BY m.category, m.name"

    # Bound the result set. These endpoints previously returned the whole
    # table; the sales register returned every invoice ever raised.
    query = page.apply(query)
    params.update(page.params)

    result = await db.execute(text(query), params)
    return {"materials": [dict(r) for r in result.mappings().all()]}


@router.get("/items/search")
async def search_items(q: str = "", limit: int = 20, db: AsyncSession = Depends(get_db), current_user: dict = Depends(get_current_user)):
    query = """
        SELECT m.id, m.code, m.name, uom.code as unit, uom.code as uom,
               m.gst_tax_rate as gst_tax_rate, m.gst_tax_rate as material_gst_rate, m.hsn_code,
               COALESCE((
                    SELECT SUM(CASE WHEN direction = 'I' THEN quantity ELSE -quantity END)
                    FROM caratloop.stock_ledger_entries
                    WHERE material_id = m.id AND company_id = m.company_id
               ), 0) AS current_stock
        FROM caratloop.materials m
        JOIN caratloop.units_of_measure uom ON uom.id = m.uom_id
        WHERE m.company_id = :cid AND m.is_active = TRUE
    """
    params = {"cid": current_user["company_id"], "limit": limit}
    if q:
        query += " AND (m.name ILIKE :q OR m.code ILIKE :q OR m.hsn_code ILIKE :q)"
        params["q"] = f"%{q}%"
    query += " ORDER BY m.name LIMIT :limit"

    res = await db.execute(text(query), params)
    return [dict(r) for r in res.mappings().all()]


@router.post("/items", dependencies=[Depends(require(*CAN_MOVE_STOCK))])
async def create_item(
    payload: CreateItemRequest,
    request: Request,
    db: AsyncSession = Depends(get_db),
    current_user: dict = Depends(get_current_user)
):
    user_id = str(current_user["id"])
    company_id = current_user["company_id"]
    ip_address = request.client.host if request.client else "0.0.0.0"
    session_id = current_user.get("session_id", "0")

    await set_audit_context(db, user_id, session_id, ip_address, payload.reason)

    try:
        is_service = str(payload.category or "").strip().lower() == "service"
        expense_acc = None
        if is_service:
            if not payload.expense_account_id:
                raise HTTPException(status_code=422, detail="A service item needs the expense ledger it is booked to (e.g. Shop Rent).")
            acc_res = await db.execute(
                text("SELECT id FROM caratloop.accounts WHERE id = CAST(:aid AS UUID) AND company_id = :cid AND is_active = TRUE"),
                {"aid": str(payload.expense_account_id), "cid": company_id},
            )
            expense_acc = acc_res.scalar()
            if not expense_acc:
                raise HTTPException(status_code=404, detail="Expense ledger account not found")

        has_opening = payload.opening_qty > 0 and not is_service
        opening_date = date.today()
        if has_opening:
            # The same lock-date / locked-year check as every other posting
            # path, before anything is written.
            await assert_period_open(db, company_id, opening_date, what="This opening stock entry")

        # Fetch uom_id
        uom_id = await resolve_uom(db, payload.uom)

        item_res = await db.execute(
            text("""
                INSERT INTO caratloop.materials (
                    company_id, uom_id, code, name, category, hsn_code,
                    gst_tax_rate, purity_standard, reorder_level
                ) VALUES (
                    :cid, :uom_id, :code, :name, :cat, :hsn,
                    :gst_rate, :purity, 10.0
                ) RETURNING id
            """),
            {
                "cid": company_id,
                "uom_id": uom_id,
                "code": payload.code,
                "name": payload.name,
                "cat": payload.category,
                "hsn": payload.hsn_code,
                "gst_rate": payload.gst_tax_rate,
                "purity": payload.purity_standard
            }
        )
        item_id = item_res.scalar()

        # If opening stock specified (never for a service: it is not stocked)
        if has_opening:
            fy_id = (await resolve_fiscal_year(db, company_id))["id"]

            loc_id = await resolve_stock_location(db, company_id)

            if loc_id and fy_id:
                await db.execute(
                    text("""
                        INSERT INTO caratloop.stock_ledger_entries (
                            company_id, fiscal_year_id, location_id, material_id, entry_date,
                            direction, transaction_type, quantity, rate, amount, sequence_no, created_by
                        ) VALUES (
                            :cid, :fyid, :loc_id, :mat_id, :edate,
                            'I', 'Opening', :qty, :rate, :amt,
                            COALESCE((SELECT MAX(sequence_no) FROM caratloop.stock_ledger_entries WHERE company_id = :cid), 0) + 1,
                            CAST(:created_by AS UUID)
                        )
                    """),
                    {
                        "cid": company_id,
                        "fyid": fy_id,
                        "loc_id": loc_id,
                        "mat_id": item_id,
                        "edate": opening_date,
                        "qty": payload.opening_qty,
                        "rate": payload.opening_rate or Decimal("0"),
                        "amt": opening_stock_value(payload.opening_qty, payload.opening_rate or 0),
                        "created_by": user_id
                    }
                )

        # Auto-assign stock/purchase/sales accounts based on category
        category_stock_map = {
            'Gold': 'STK-001', 'Silver': 'STK-003', 'Diamond': 'STK-004',
            'Ruby': 'STK-005', 'Emerald': 'STK-006', 'Sapphire': 'STK-007',
        }
        stk_code = category_stock_map.get(payload.category, 'STK-008')

        if is_service:
            # A purchase line of a service debits the material's stock account
            # (see purchases._resolve_material); for a service that is the
            # expense ledger. No stock, no sales account.
            await db.execute(
                text("UPDATE caratloop.materials SET stock_account_id = :sid, purchase_account_id = :sid, "
                     "is_raw_material = FALSE, is_finished_good = FALSE WHERE id = :mid"),
                {"sid": str(expense_acc), "mid": item_id},
            )
            await db.commit()
            return {"status": "success", "id": str(item_id), "code": payload.code}

        stk_res = await db.execute(text("SELECT id FROM caratloop.accounts WHERE code = :code AND company_id = :cid LIMIT 1"), {"code": stk_code, "cid": company_id})
        sal_res = await db.execute(text("SELECT id FROM caratloop.accounts WHERE code = 'SAL-001' AND company_id = :cid LIMIT 1"), {"cid": company_id})
        stk_id = stk_res.scalar()
        sal_id = sal_res.scalar()

        if stk_id:
            await db.execute(text("UPDATE caratloop.materials SET stock_account_id = :sid, purchase_account_id = :sid, sales_account_id = :salid WHERE id = :mid"), {"sid": stk_id, "salid": sal_id, "mid": item_id})

        await db.commit()
        return {"status": "success", "id": str(item_id), "code": payload.code}
    except HTTPException:
        # Deliberate 4xx responses (validation, authorisation,
        # insufficient stock, unbalanced entry) must not be
        # rewritten as a 500.
        await db.rollback()
        raise
    except Exception as e:
        await db.rollback()
        logger.exception("Failed to create stock item")
        raise HTTPException(
            status_code=500,
            detail="Failed to create stock item. The operation was rolled back and nothing was saved.",
        ) from e


@router.patch("/items/{id}", dependencies=[Depends(require(*CAN_MOVE_STOCK))])
async def update_item(
    id: UUID,
    payload: UpdateItemRequest,
    request: Request,
    db: AsyncSession = Depends(get_db),
    current_user: dict = Depends(get_current_user)
):
    user_id = str(current_user["id"])
    company_id = current_user["company_id"]
    ip_address = request.client.host if request.client else "0.0.0.0"
    session_id = current_user.get("session_id", "0")

    await set_audit_context(db, user_id, session_id, ip_address, payload.reason)

    try:
        update_fields = []
        params = {"id": str(id), "cid": company_id}
        for field, value in payload.dict(exclude_unset=True).items():
            if field != "reason" and value is not None:
                update_fields.append(f"{field} = :{field}")
                params[field] = value

        if payload.expense_account_id is not None:
            acc_res = await db.execute(
                text("SELECT id FROM caratloop.accounts WHERE id = CAST(:aid AS UUID) AND company_id = :cid AND is_active = TRUE"),
                {"aid": str(payload.expense_account_id), "cid": company_id},
            )
            if not acc_res.scalar():
                raise HTTPException(status_code=404, detail="Expense ledger account not found")
            update_fields.append("stock_account_id = CAST(:expense_account_id AS UUID)")
            update_fields.append("purchase_account_id = CAST(:expense_account_id AS UUID)")
            params["expense_account_id"] = str(payload.expense_account_id)
        if update_fields:
            query = f"UPDATE caratloop.materials SET {', '.join(update_fields)} WHERE id = :id AND company_id = :cid RETURNING id"
            result = await db.execute(text(query), params)
            if not result.scalar():
                raise HTTPException(status_code=404, detail="Item not found")
            await db.commit()

        return {"status": "success"}
    except HTTPException:
        # Deliberate 4xx responses (validation, authorisation,
        # insufficient stock, unbalanced entry) must not be
        # rewritten as a 500.
        await db.rollback()
        raise
    except Exception as e:
        await db.rollback()
        logger.exception("Failed to update stock item")
        raise HTTPException(
            status_code=500,
            detail="Failed to update stock item. The operation was rolled back and nothing was saved.",
        ) from e


@router.get("/items/{id}/ledger")
async def get_item_ledger(
    id: UUID,
    db: AsyncSession = Depends(get_db),
    current_user: dict = Depends(get_current_user)
):
    """
    [CGST Rule 56(2)] Stock Movement Ledger for a specific stock item with running balances.
    """
    # 1. Fetch Item details
    item_res = await db.execute(
        text("""
            SELECT m.id, m.code, m.name, m.category, m.hsn_code, m.gst_tax_rate, uom.code AS uom_code, uom.name AS uom_name
            FROM caratloop.materials m
            JOIN caratloop.units_of_measure uom ON uom.id = m.uom_id
            WHERE m.id = :id AND m.company_id = :cid
        """),
        {"id": str(id), "cid": current_user["company_id"]}
    )
    item = item_res.mappings().first()
    if not item:
        raise HTTPException(status_code=404, detail="Stock item not found")

    # 2. Fetch Stock Ledger Entries with running balance
    entries_res = await db.execute(
        text("""
            SELECT
                sle.id, sle.entry_date, sle.direction, sle.transaction_type,
                sle.quantity, sle.amount, sle.gross_weight, sle.net_weight,
                sle.source_document_type, sle.source_document_id, sle.source_document_no, sle.sequence_no,
                sle.remarks, sle.created_at
            FROM caratloop.stock_ledger_entries sle
            WHERE sle.material_id = :mid AND sle.company_id = :cid
            ORDER BY sle.sequence_no ASC, sle.created_at ASC
        """),
        {"mid": str(id), "cid": current_user["company_id"]}
    )
    entries = [dict(r) for r in entries_res.mappings().all()]

    # Compute running balance line-by-line
    running_balance = Decimal("0")
    for e in entries:
        qty = to_decimal(e["quantity"])
        if e["direction"] == 'I':
            running_balance += qty
        else:
            running_balance -= qty
        e["running_balance"] = running_balance.quantize(_FOUR_PLACES)

    return {
        "item": dict(item),
        "closing_stock": running_balance.quantize(_FOUR_PLACES),
        "uom_code": item["uom_code"],
        "entries": entries
    }



@router.get("/items/{id}")
async def get_item(id: str, db: AsyncSession = Depends(get_db), current_user: dict = Depends(get_current_user)):
    res = await db.execute(text("SELECT * FROM caratloop.materials WHERE id = :id AND company_id = :cid"), {"id": id, "cid": current_user["company_id"]})
    row = res.mappings().first()
    if not row:
        raise HTTPException(status_code=404, detail="Item not found")
    return dict(row)


class OpeningStockItem(BaseModel):
    material_id: UUID
    quantity: Decimal
    rate: Decimal = Field(default=Decimal("0"), ge=0)
    gross_weight: Optional[Decimal] = None
    net_weight: Optional[Decimal] = None
    location_id: Optional[UUID] = None
    entry_date: Optional[date] = None

class BatchOpeningStockRequest(BaseModel):
    items: List[OpeningStockItem]
    reason: str = "Opening stock initialization"


@router.post("/opening-stock", dependencies=[Depends(require(*CAN_AMEND))])
async def record_opening_stock(
    payload: BatchOpeningStockRequest,
    request: Request,
    db: AsyncSession = Depends(get_db),
    current_user: dict = Depends(get_current_user)
):
    """
    [CGST Rule 56(2)] Record Opening Stock entries in stock ledger.
    """
    user_id = str(current_user["id"])
    company_id = current_user["company_id"]
    ip_address = request.client.host if request.client else "0.0.0.0"
    session_id = current_user.get("session_id", "0")

    await set_audit_context(db, user_id, session_id, ip_address, payload.reason)
    # Each row carries its own date; the request has none (this read
    # payload.entry_date, which does not exist, and failed with a 500).
    for d in sorted({item.entry_date or date.today() for item in payload.items if item.quantity > 0}):
        await assert_period_open(db, company_id, d, what="This opening stock entry")

    try:
        fy_id = (await resolve_fiscal_year(db, company_id))["id"]

        loc_id = await resolve_stock_location(db, company_id)

        inserted_count = 0
        for item in payload.items:
            if item.quantity <= 0:
                continue
            entry_date = item.entry_date or date.today()
            target_loc = str(item.location_id) if item.location_id else str(loc_id)
            total_amt = opening_stock_value(item.quantity, item.rate or 0)

            await db.execute(
                text("""
                    INSERT INTO caratloop.stock_ledger_entries (
                        company_id, fiscal_year_id, location_id, material_id, entry_date,
                        direction, transaction_type, quantity, rate, amount, gross_weight, net_weight,
                        sequence_no, created_by
                    ) VALUES (
                        :cid, :fyid, :loc_id, :mat_id, :edate,
                        'I', 'Opening', :qty, :rate, :amt, :gw, :nw,
                        COALESCE((SELECT MAX(sequence_no) FROM caratloop.stock_ledger_entries WHERE company_id = :cid), 0) + 1,
                        CAST(:created_by AS UUID)
                    )
                """),
                {
                    "cid": company_id,
                    "fyid": str(fy_id),
                    "loc_id": target_loc,
                    "mat_id": str(item.material_id),
                    "edate": entry_date,
                    "qty": to_decimal(item.quantity),
                    "rate": to_decimal(item.rate or 0),
                    "amt": total_amt,
                    "gw": to_decimal(item.gross_weight or 0),
                    "nw": to_decimal(item.net_weight or 0),
                    "created_by": user_id
                }
            )
            inserted_count += 1

        await db.commit()
        return {"status": "success", "inserted_count": inserted_count}
    except HTTPException:
        # Deliberate 4xx responses (validation, authorisation,
        # insufficient stock, unbalanced entry) must not be
        # rewritten as a 500.
        await db.rollback()
        raise
    except Exception as e:
        await db.rollback()
        logger.exception("Failed to record opening stock")
        raise HTTPException(
            status_code=500,
            detail="Failed to record opening stock. The operation was rolled back and nothing was saved.",
        ) from e