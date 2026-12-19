"""Voucher payloads carry money as Decimal, rounded half-up to the paisa.

They were float: the manual journal compared 0.1 + 0.2 against 0.3 in binary
floating point with a one-paisa tolerance, and a zero contra or a line with
both sides set reached the journal_entry_lines CHECK and came back as a 500.
"""

import json
from decimal import Decimal

import pytest
from pydantic import ValidationError

from app.api.v1.vouchers import (
    ContraPayload,
    CreditNotePayload,
    DebitNotePayload,
    JournalLine,
    JournalPayload,
    ReceiptPaymentPayload,
)

A = "00000000-0000-0000-0000-00000000000a"
B = "00000000-0000-0000-0000-00000000000b"


def test_journal_lines_are_decimal_and_balance_exactly():
    payload = JournalPayload.model_validate_json(json.dumps({
        "date": "2026-04-01", "narration": "x",
        "lines": [
            {"account_id": A, "debit": 0.1, "credit": 0},
            {"account_id": A, "debit": 0.2, "credit": 0},
            {"account_id": B, "debit": 0, "credit": 0.3},
        ],
    }))
    dr = sum(l.debit for l in payload.lines)
    cr = sum(l.credit for l in payload.lines)
    assert isinstance(dr, Decimal)
    assert dr == cr == Decimal("0.30")


def test_money_rounds_half_up_to_the_paisa():
    p = ContraPayload.model_validate_json(json.dumps({
        "from_account_id": A, "to_account_id": B, "amount": 600.005,
        "date": "2026-04-01", "narration": "x",
    }))
    assert p.amount == Decimal("600.01")


@pytest.mark.parametrize("line", [
    {"debit": 5, "credit": 5},
    {"debit": 0, "credit": 0},
    {"debit": -5, "credit": 0},
    {"debit": 0, "credit": 0.004},  # rounds to zero
])
def test_journal_line_must_have_exactly_one_positive_side(line):
    with pytest.raises(ValidationError):
        JournalLine(account_id=A, **line)


@pytest.mark.parametrize("amount", [0, -1])
def test_contra_amount_must_be_positive(amount):
    with pytest.raises(ValidationError):
        ContraPayload(from_account_id=A, to_account_id=B, amount=amount,
                      date="2026-04-01", narration="x")


def test_other_voucher_payloads_hold_decimal():
    r = ReceiptPaymentPayload(party_id=A, bank_account_id=B, amount=0.1,
                              date="2026-04-01", narration="x")
    c = CreditNotePayload(party_id=A, original_invoice_id=B, material_value=0.1,
                          making_charges=0.2, reason="x", date="2026-04-01")
    d = DebitNotePayload(party_id=A, original_purchase_id=B, amount=0.1,
                         reason="x", date="2026-04-01")
    assert r.amount == Decimal("0.10")
    assert c.material_value + c.making_charges == Decimal("0.30")
    assert d.amount == Decimal("0.10")
