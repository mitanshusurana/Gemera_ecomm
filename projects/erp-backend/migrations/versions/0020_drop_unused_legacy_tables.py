"""Drop four unused tables from the legacy baseline.

payment_receipts, payment_allocations, debit_notes and job_work_orders were
created in 0001 and are used by no code. Each is dropped only when empty; see
the SQL file for the reasoning.

Revision ID: 0020
Revises: 0019
"""
from pathlib import Path

from alembic import op

revision = "0020"
down_revision = "0019"
branch_labels = None
depends_on = None

SQL_FILE = Path(__file__).resolve().parents[1] / "sql" / "0020_drop_unused_legacy_tables.sql"


def upgrade() -> None:
    op.execute(SQL_FILE.read_text(encoding="utf-8"))


def downgrade() -> None:
    # The tables held no rows and no code used them, so there is nothing to
    # bring back. Their definitions remain in 0001 for anyone who needs them.
    pass
