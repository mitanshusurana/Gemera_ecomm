"""Stored bill scans.

Adds caratloop.document_attachments, the table behind /api/v1/attachments:
the file a purchase bill's attachment_url points at.

Revision ID: 0019
Revises: 0018
"""
from pathlib import Path

from alembic import op

revision = "0019"
down_revision = "0018"
branch_labels = None
depends_on = None

SQL_FILE = Path(__file__).resolve().parents[1] / "sql" / "0019_document_attachments.sql"


def upgrade() -> None:
    op.execute(SQL_FILE.read_text(encoding="utf-8"))


def downgrade() -> None:
    op.execute("DROP TABLE IF EXISTS caratloop.document_attachments")
