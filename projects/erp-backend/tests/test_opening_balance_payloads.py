"""Opening balances are Decimal on a validated D/C side.

They were float with a free-text side. accounts.opening_balance_type has no
CHECK and app.core.balances.signed_opening reads anything not starting with
'D' as a credit, so a stray value silently moved the balance to the other side
of the trial balance. normal_balance does have a CHECK, so a bad value came
back as a 500 instead of a 422.
"""

import json
from decimal import Decimal

import pytest
from pydantic import ValidationError

from app.api.v1.accounting import CreateAccountRequest, UpdateOpeningBalanceRequest


def test_opening_balance_is_decimal_to_the_paisa():
    p = UpdateOpeningBalanceRequest.model_validate_json(
        json.dumps({"opening_balance": 1234.565, "opening_balance_type": "C"})
    )
    assert p.opening_balance == Decimal("1234.57")
    assert p.opening_balance_type == "C"


@pytest.mark.parametrize("body", [
    {"opening_balance": 100, "opening_balance_type": "X"},
    {"opening_balance": 100, "opening_balance_type": "Dr"},
    {"opening_balance": -100, "opening_balance_type": "D"},
])
def test_bad_opening_balance_is_refused(body):
    with pytest.raises(ValidationError):
        UpdateOpeningBalanceRequest(**body)


def test_create_account_validates_sides_and_defaults():
    ok = CreateAccountRequest(code="X1", name="X", group_code="G")
    assert ok.opening_balance == Decimal("0.00") and ok.normal_balance == "D"
    for bad in ({"normal_balance": "Q"}, {"opening_balance_type": "Q"}, {"opening_balance": -1}):
        with pytest.raises(ValidationError):
            CreateAccountRequest(code="X1", name="X", group_code="G", **bad)
