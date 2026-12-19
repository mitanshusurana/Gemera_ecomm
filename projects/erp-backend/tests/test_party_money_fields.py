"""Party opening balance and credit limit are Decimal; the side is D/C.

They were float, and the opening-balance side was free text cut to its first
letter: 'X' reached accounts.opening_balance_type (no CHECK) and was read as a
credit by app.core.balances.signed_opening.
"""

import json
from decimal import Decimal

import pytest
from pydantic import ValidationError

from app.api.v1.parties import CreatePartyRequest, UpdatePartyRequest


def _create(**kw):
    return CreatePartyRequest(party_type="Customer", name="A", **kw)


def test_ui_payload_still_parses_and_is_decimal():
    p = CreatePartyRequest.model_validate_json(json.dumps({
        "party_type": "Customer", "name": "A", "credit_limit": 0,
        "opening_balance": 1500.5, "opening_bal_type": "Cr",
    }))
    assert p.opening_balance == Decimal("1500.5")
    assert isinstance(p.credit_limit, Decimal)


@pytest.mark.parametrize("side", ["Dr", "Cr", "D", "C", "dr", "cr"])
def test_accepted_sides(side):
    assert _create(opening_bal_type=side).opening_bal_type[:1].upper() in ("D", "C")


@pytest.mark.parametrize("bad", [
    {"opening_bal_type": "X"},
    {"opening_bal_type": "Debit"},
    {"opening_balance": -1},
    {"credit_limit": -1},
])
def test_bad_values_are_refused(bad):
    with pytest.raises(ValidationError):
        _create(**bad)


def test_update_credit_limit_is_decimal():
    assert UpdatePartyRequest(credit_limit=0.1).credit_limit == Decimal("0.1")
    with pytest.raises(ValidationError):
        UpdatePartyRequest(credit_limit=-5)
