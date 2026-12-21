"""Stored bill scans (app/core/attachments.py, app/api/v1/attachments.py, migration 0019).

The purchases screen used to save an invented '/uploads/<time>_<name>' path
and throw the file away. These tests pin what replaced it: the file is
checked by its own bytes, capped at 5 MB, stored under a cleaned name, and
handed back only to the company that uploaded it.

The pure rules are tested directly. The endpoints are driven over HTTP with
FastAPI's test client against the real /api/v1 router, with the database
session replaced by a small in-memory stand-in for the one table.

A scan is uploaded before its bill is saved, so some uploads never get a
bill. The last section pins the clean-up each upload runs: a day's grace, the
caller's company only, and never a file that a bill points at.
"""

import io
import logging
import re
from datetime import datetime, timedelta, timezone
from pathlib import Path
from uuid import uuid4

import pytest
from fastapi import FastAPI, HTTPException
from fastapi.testclient import TestClient

from app.api.v1 import attachments as api
from app.api.v1.purchases import CreatePurchaseInvoiceRequest
from app.api.v1.router import api_router
from app.core.attachments import (
    ALLOWED_TYPES,
    MAX_BYTES,
    MAX_NAME_LENGTH,
    ORPHAN_GRACE_HOURS,
    URL_PREFIX,
    attachment_url,
    check_size,
    content_disposition,
    is_orphaned,
    sanitise_file_name,
    sniff_content_type,
    stored_attachment_url,
    verified_content_type,
)
from app.core.database import get_db
from app.core.security import get_current_user
from conftest import StubResult

ROOT = Path(__file__).resolve().parents[1]
SRC = io.open(ROOT / "app" / "api" / "v1" / "attachments.py", encoding="utf-8").read()
SQL = io.open(ROOT / "migrations" / "sql" / "0019_document_attachments.sql", encoding="utf-8").read()
VERSION = io.open(ROOT / "migrations" / "versions" / "0019_document_attachments.py", encoding="utf-8").read()

PDF = b"%PDF-1.4\n1 0 obj\n<< >>\nendobj\ntrailer\n<< >>\n%%EOF\n"
JPEG = b"\xff\xd8\xff\xe0\x00\x10JFIF\x00\x01\x01\x00\x00\x01\x00\x01\x00\x00\xff\xd9"
PNG = b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01\x08\x06\x00\x00\x00"
WEBP = b"RIFF\x1a\x00\x00\x00WEBPVP8 \x0e\x00\x00\x00" + b"\x00" * 14
EXE = b"MZ\x90\x00\x03\x00\x00\x00\x04\x00\x00\x00\xff\xff\x00\x00"
HTML = b"<!DOCTYPE html><html><script>alert(1)</script></html>"


# ── what the file is ─────────────────────────────────────────────────────────
def test_the_type_is_read_from_the_leading_bytes():
    assert sniff_content_type(PDF) == "application/pdf"
    assert sniff_content_type(JPEG) == "image/jpeg"
    assert sniff_content_type(PNG) == "image/png"
    assert sniff_content_type(WEBP) == "image/webp"
    for other in (EXE, HTML, b"", b"RIFF\x00\x00\x00\x00WAVEfmt ", b"GIF89a\x01\x00", b" %PDF-1.4"):
        assert sniff_content_type(other) is None, other


def test_an_accepted_file_is_stored_under_the_type_its_bytes_have():
    assert verified_content_type("application/pdf", PDF) == "application/pdf"
    assert verified_content_type("image/png", PNG) == "image/png"
    assert verified_content_type("image/webp", WEBP) == "image/webp"
    # Spelling and parameters in the header do not matter.
    assert verified_content_type("image/jpg", JPEG) == "image/jpeg"
    assert verified_content_type("Image/JPEG; charset=binary", JPEG) == "image/jpeg"


@pytest.mark.parametrize("header, data", [
    ("application/pdf", EXE),            # a program renamed bill.pdf
    ("application/pdf", HTML),           # a page that would run in the ERP's origin
    ("image/png", JPEG),                 # a real image, but not the one declared
    ("image/jpeg", PDF),
    ("image/png", b"\x89PNG but not really"),
])
def test_contents_that_do_not_match_the_declared_type_are_refused(header, data):
    with pytest.raises(HTTPException) as exc:
        verified_content_type(header, data)
    assert exc.value.status_code == 415


@pytest.mark.parametrize("header", ["text/html", "image/svg+xml", "image/gif", "application/octet-stream",
                                    "application/json", "", None])
def test_a_type_outside_the_four_is_refused_even_when_the_bytes_are_fine(header):
    with pytest.raises(HTTPException) as exc:
        verified_content_type(header, PDF)
    assert exc.value.status_code == 415 and "PDF, JPEG, PNG or WebP" in exc.value.detail


# ── how big it may be ────────────────────────────────────────────────────────
def test_the_limit_is_five_megabytes_and_inclusive():
    assert MAX_BYTES == 5 * 1024 * 1024
    check_size(1)
    check_size(MAX_BYTES)
    with pytest.raises(HTTPException) as exc:
        check_size(MAX_BYTES + 1)
    assert exc.value.status_code == 413 and "5 MB" in exc.value.detail
    with pytest.raises(HTTPException) as exc:
        check_size(0)
    assert exc.value.status_code == 400


class _Stream:
    """A request with no Content-Length whose body arrives in chunks."""

    def __init__(self, chunks, headers=None):
        self.headers = headers or {}
        self._chunks = chunks
        self.read = 0

    async def stream(self):
        for chunk in self._chunks:
            self.read += 1
            yield chunk


async def test_a_body_with_no_declared_length_is_cut_off_at_the_limit():
    megabyte = b"\x00" * (1024 * 1024)
    request = _Stream([megabyte] * 50)
    with pytest.raises(HTTPException) as exc:
        await api.read_body(request)
    assert exc.value.status_code == 413
    assert request.read == 6, "reading must stop at the first chunk past 5 MB, not after the whole upload"


async def test_a_declared_length_over_the_limit_is_refused_before_anything_is_read():
    request = _Stream([b"x"], headers={"content-length": str(MAX_BYTES + 1)})
    with pytest.raises(HTTPException) as exc:
        await api.read_body(request)
    assert exc.value.status_code == 413 and request.read == 0


async def test_a_body_within_the_limit_is_returned_whole():
    assert await api.read_body(_Stream([b"%PDF-", b"1.4", b""])) == b"%PDF-1.4"


# ── what it is called ────────────────────────────────────────────────────────
@pytest.mark.parametrize("raw, content_type, expected", [
    ("bill.pdf", "application/pdf", "bill.pdf"),
    ("Sharma Gems - Inv 114 (Nov).PDF", "application/pdf", "Sharma Gems - Inv 114 (Nov).pdf"),
    # Directory parts, either separator.
    ("../../etc/passwd", "application/pdf", "passwd.pdf"),
    ("C:\\fakepath\\scan 01.jpeg", "image/jpeg", "scan 01.jpeg"),
    ("/var/www/uploads/photo.png", "image/png", "photo.png"),
    ("..\\..\\windows\\win.ini", "image/png", "win.ini.png"),
    # Nothing left once the path is gone.
    ("", "image/webp", "bill-scan.webp"),
    (None, "application/pdf", "bill-scan.pdf"),
    ("..", "application/pdf", "bill-scan.pdf"),
    ("uploads/", "image/png", "bill-scan.png"),
    (".pdf", "application/pdf", "bill-scan.pdf"),
    # The extension follows the verified type, not the name.
    ("invoice.exe", "application/pdf", "invoice.exe.pdf"),
    ("photo.png", "image/jpeg", "photo.png.jpg"),
    ("page.html", "image/png", "page.html.png"),
    (".htaccess", "image/png", "htaccess.png"),
    # Characters that could break a header, a shell or a page.
    ('a"b.pdf', "application/pdf", "a_b.pdf"),
    ("bill\r\nSet-Cookie: x=1.pdf", "application/pdf", "bill_Set-Cookie_ x_1.pdf"),
    ("<img src=x onerror=alert(1)>.png", "image/png", "img src_x onerror_alert(1).png"),
    ("a;b|c&d$e`f.pdf", "application/pdf", "a_b_c_d_e_f.pdf"),
    ("nul\x00byte.pdf", "application/pdf", "nul_byte.pdf"),
    ("%2e%2e%2fsecret.pdf", "application/pdf", "2e_2e_2fsecret.pdf"),
    # Other scripts are kept, marks included.
    ("बिल नवंबर.pdf", "application/pdf", "बिल नवंबर.pdf"),
])
def test_file_names_are_cleaned(raw, content_type, expected):
    assert sanitise_file_name(raw, content_type) == expected


def test_a_long_name_is_cut_and_keeps_its_extension():
    name = sanitise_file_name("x" * 500 + ".pdf", "application/pdf")
    assert len(name) == MAX_NAME_LENGTH and name.endswith("x.pdf")
    column = int(re.search(r"file_name\s+VARCHAR\((\d+)\)", SQL).group(1))
    assert MAX_NAME_LENGTH <= column


@pytest.mark.parametrize("raw", [
    "../../etc/passwd", "a/b\\c", "..", "con\x00.pdf", 'q"uote.pdf', "new\nline.pdf", "tab\there.pdf",
    "\u202egnp.exe", "x" * 1000, "", "...", "///", "\\\\\\", " . ", "a\x7fb.pdf",
])
@pytest.mark.parametrize("content_type", sorted(ALLOWED_TYPES))
def test_a_cleaned_name_is_always_safe(raw, content_type):
    name = sanitise_file_name(raw, content_type)
    assert 5 <= len(name) <= MAX_NAME_LENGTH
    assert re.fullmatch(r"[\w ()-][\w .()-]*\.(pdf|jpg|jpeg|png|webp)", name), name
    assert not any(ch in name for ch in '/\\"\r\n\t\x00')
    assert sanitise_file_name(name, content_type) == name, "cleaning twice must change nothing"


def test_the_download_header_cannot_be_broken_by_a_stored_name():
    assert content_disposition("bill.pdf") == 'inline; filename="bill.pdf"'
    # A name in another script travels in the RFC 5987 form; the quoted part stays ASCII.
    value = content_disposition("बिल.pdf")
    assert value.startswith('inline; filename="') and "filename*=UTF-8''%E0%A4%AC" in value
    value.encode("latin-1")
    # Even a row that was never cleaned cannot add a header or close the quote.
    hostile = content_disposition('x".pdf\r\nSet-Cookie: a=b')
    assert "\r" not in hostile and "\n" not in hostile and hostile.count('"') == 2


# ── what a bill may point at ─────────────────────────────────────────────────
def test_only_a_stored_file_counts_as_a_scan():
    good = f"/api/v1/attachments/{uuid4()}"
    assert stored_attachment_url(good) == good
    for placeholder in ("/uploads/1734690000000_bill.pdf", "", None, "   ", "/api/v1/attachments/",
                        "/api/v1/attachments/not-a-uuid", good + "/../../auth/me", "https://example.com" + good,
                        "javascript:alert(1)"):
        assert stored_attachment_url(placeholder) is None, placeholder


def test_a_purchase_bill_keeps_a_stored_scan_and_drops_a_placeholder():
    def bill(url):
        return CreatePurchaseInvoiceRequest(supplier_id=uuid4(), invoice_date="2026-12-01", items=[], attachment_url=url)

    good = f"/api/v1/attachments/{uuid4()}"
    assert bill(good).attachment_url == good
    assert bill("/uploads/1734690000000_bill.pdf").attachment_url is None
    assert bill("").attachment_url is None
    assert bill(None).attachment_url is None


# ── the endpoints, over HTTP ─────────────────────────────────────────────────
# The three conditions of the clean-up DELETE, as the endpoint writes them
# (white space collapsed). The stand-in applies each one only when the
# statement carries it word for word.
ORPHAN_COMPANY = "da.company_id = :cid"
ORPHAN_AGE = "da.created_at < now() - make_interval(hours => CAST(:grace_hours AS INTEGER))"
ORPHAN_UNREFERENCED = (
    "NOT EXISTS ( SELECT 1 FROM caratloop.purchase_invoices pi "
    "WHERE lower(btrim(pi.attachment_url)) = CAST(:url_prefix AS TEXT) || CAST(da.id AS TEXT) )"
)


class _Savepoint:
    """``async with session.begin_nested()``: on an error the rows go back to
    what they were, the transaction is usable again, and the error is passed on."""

    def __init__(self, store):
        self.store = store

    async def __aenter__(self):
        self.store.savepoints += 1
        self.kept = dict(self.store.rows)
        return self

    async def __aexit__(self, exc_type, exc, tb):
        if exc_type is not None:
            self.store.rows = self.kept
            self.store.aborted = False
            self.store.savepoint_rollbacks += 1
        return False


class AttachmentStore:
    """Stands in for the session: keeps the rows the INSERT is given, answers
    the SELECT with whatever its own WHERE clause would let through, and
    removes what the clean-up DELETE's own WHERE clause would remove.

    Each condition is applied only when the statement carries it, so the
    scoping tests fail if a predicate is ever dropped from a query: a DELETE
    without the company filter clears every company, one without the bill
    check clears files that bills point at.

    ``bills`` is caratloop.purchase_invoices. A failed statement leaves the
    transaction aborted, as PostgreSQL does, and an aborted transaction
    cannot be committed; only a savepoint's rollback clears that.
    """

    def __init__(self):
        self.rows = {}
        self.bills = []
        self.commits = 0
        self.now = datetime(2026, 12, 21, 11, 0, tzinfo=timezone.utc)
        self.fail_cleanup = False
        self.aborted = False
        self.savepoints = 0
        self.savepoint_rollbacks = 0
        self.deletes = 0

    def begin_nested(self):
        return _Savepoint(self)

    def _clean_up_removes(self, sql, params, attachment_id, row):
        if ORPHAN_COMPANY in sql and row["cid"] != params["cid"]:
            return False
        if ORPHAN_AGE in sql and not row["created_at"] < self.now - timedelta(hours=params["grace_hours"]):
            return False
        if ORPHAN_UNREFERENCED in sql:
            url = params["url_prefix"] + attachment_id
            if any((bill["attachment_url"] or "").strip(" ").lower() == url for bill in self.bills):
                return False
        return True

    async def execute(self, statement, params=None):
        sql = " ".join(str(statement).split())
        params = dict(params or {})
        if self.aborted:
            raise RuntimeError("current transaction is aborted, commands ignored until end of transaction block")
        if sql.startswith("INSERT INTO caratloop.document_attachments"):
            new_id = uuid4()
            self.rows[str(new_id)] = {**params, "created_at": self.now}
            return StubResult([{"id": new_id}])
        if sql.startswith("DELETE FROM caratloop.document_attachments"):
            self.deletes += 1
            if self.fail_cleanup:
                self.aborted = True
                raise RuntimeError("deadlock detected")
            gone = [i for i, row in self.rows.items() if self._clean_up_removes(sql, params, i, row)]
            for i in gone:
                del self.rows[i]
            return StubResult(rowcount=len(gone))
        if "FROM caratloop.document_attachments" in sql:
            row = self.rows.get(params["id"])
            if row is None:
                return StubResult()
            if "company_id = :cid" in sql and row["cid"] != params["cid"]:
                return StubResult()
            return StubResult([{"file_name": row["file_name"], "content_type": row["content_type"], "content": row["content"]}])
        return StubResult()

    async def commit(self):
        if self.aborted:
            raise RuntimeError("current transaction is aborted, commands ignored until end of transaction block")
        self.commits += 1


COMPANY_A, COMPANY_B = uuid4(), uuid4()
ACCOUNTANT_A = {"id": uuid4(), "role": "accountant", "company_id": COMPANY_A, "is_active": True}
READER_A = {"id": uuid4(), "role": "read_only", "company_id": COMPANY_A, "is_active": True}
OWNER_B = {"id": uuid4(), "role": "owner", "company_id": COMPANY_B, "is_active": True}


@pytest.fixture
def erp():
    """(client, store, sign_in): the /api/v1 router with a fake table behind it."""
    app = FastAPI()
    app.include_router(api_router, prefix="/api/v1")
    store = AttachmentStore()

    async def _db():
        yield store

    app.dependency_overrides[get_db] = _db

    def sign_in(user):
        if user is None:
            app.dependency_overrides.pop(get_current_user, None)
        else:
            app.dependency_overrides[get_current_user] = lambda: user

    sign_in(ACCOUNTANT_A)
    return TestClient(app), store, sign_in


def _upload(client, data, content_type="application/pdf", file_name="bill.pdf"):
    return client.post("/api/v1/attachments", params={"file_name": file_name}, content=data,
                       headers={"Content-Type": content_type})


def test_upload_stores_the_file_for_the_callers_company(erp):
    client, store, _ = erp
    res = _upload(client, PDF, file_name="C:\\fakepath\\Sharma Gems Nov.PDF")
    assert res.status_code == 200, res.text
    body = res.json()
    assert set(body) == {"id", "file_name", "content_type", "size_bytes", "url"}
    assert body["url"] == f"/api/v1/attachments/{body['id']}" and stored_attachment_url(body["url"]) == body["url"]
    assert body["file_name"] == "Sharma Gems Nov.pdf"
    assert body["content_type"] == "application/pdf" and body["size_bytes"] == len(PDF)

    row = store.rows[body["id"]]
    assert row["content"] == PDF and row["size_bytes"] == len(PDF)
    assert row["cid"] == str(COMPANY_A) and row["uid"] == str(ACCOUNTANT_A["id"])
    assert store.commits == 1


def test_upload_takes_the_raw_body_not_a_form(erp):
    client, store, _ = erp
    for data, content_type in ((JPEG, "image/jpeg"), (PNG, "image/png"), (WEBP, "image/webp")):
        res = _upload(client, data, content_type, "scan")
        assert res.status_code == 200, res.text
        assert store.rows[res.json()["id"]]["content"] == data
    # A multipart form is not the file: its first bytes are a boundary line.
    res = client.post("/api/v1/attachments", params={"file_name": "bill.pdf"}, files={"file": ("bill.pdf", PDF, "application/pdf")})
    assert res.status_code == 415 and len(store.rows) == 3


def test_upload_refuses_a_file_whose_bytes_are_not_what_it_claims(erp):
    client, store, _ = erp
    for data, content_type in ((EXE, "application/pdf"), (HTML, "image/png"), (JPEG, "image/png"), (PDF, "text/html")):
        res = _upload(client, data, content_type)
        assert res.status_code == 415, (content_type, res.text)
        assert isinstance(res.json()["detail"], str)
    assert store.rows == {} and store.commits == 0


def test_upload_refuses_more_than_five_megabytes(erp):
    client, store, _ = erp
    at_limit = PDF + b"\x00" * (MAX_BYTES - len(PDF))
    assert _upload(client, at_limit).status_code == 200
    res = _upload(client, at_limit + b"\x00")
    assert res.status_code == 413 and "5 MB" in res.json()["detail"]
    assert _upload(client, b"").status_code == 400
    assert len(store.rows) == 1


def test_upload_needs_a_role_that_may_post(erp):
    client, store, sign_in = erp
    sign_in(READER_A)
    assert _upload(client, PDF).status_code == 403
    sign_in(None)                                   # no token at all
    assert _upload(client, PDF).status_code in (401, 403)
    assert store.rows == {}
    assert '@router.post("/attachments", dependencies=[Depends(require(*CAN_POST))])' in SRC


def test_download_returns_the_file_with_headers_that_stop_sniffing(erp):
    client, _, sign_in = erp
    url = _upload(client, PNG, "image/png", "stone photo.png").json()["url"]
    sign_in(READER_A)                               # reading needs no posting role
    res = client.get(url)
    assert res.status_code == 200 and res.content == PNG
    assert res.headers["content-type"] == "image/png"
    assert res.headers["content-disposition"] == 'inline; filename="stone photo.png"'
    assert res.headers["x-content-type-options"] == "nosniff"
    assert "no-store" in res.headers["cache-control"]


def test_another_companys_file_is_not_found(erp):
    client, store, sign_in = erp
    url = _upload(client, PDF).json()["url"]
    sign_in(OWNER_B)
    res = client.get(url)
    assert res.status_code == 404 and res.content != PDF
    # Indistinguishable from an id that was never issued.
    assert client.get(f"/api/v1/attachments/{uuid4()}").json() == res.json()
    sign_in(ACCOUNTANT_A)
    assert client.get(url).status_code == 200
    assert "WHERE id = :id AND company_id = :cid" in " ".join(SRC.split())


def test_download_needs_a_signed_in_user_and_a_real_id(erp):
    client, _, sign_in = erp
    url = _upload(client, PDF).json()["url"]
    assert client.get("/api/v1/attachments/not-a-uuid").status_code == 422
    sign_in(None)
    assert client.get(url).status_code in (401, 403)


# ── the migration and the code agree ─────────────────────────────────────────
def test_migration_matches_the_code():
    m = re.search(r"CREATE TABLE IF NOT EXISTS caratloop\.document_attachments \((.*?)\n\);", SQL, re.S)
    cols = {ln.strip().split(" ")[0] for ln in m.group(1).splitlines()
            if ln.strip() and not ln.strip().startswith(("CONSTRAINT", "'", ")", "]"))}
    assert cols == {"id", "company_id", "file_name", "content_type", "size_bytes", "content", "uploaded_by", "created_at"}
    for col in re.findall(r"\w+", SRC.split("INSERT INTO caratloop.document_attachments (")[1].split(")")[0]):
        assert col in cols, col
    assert re.search(r"content\s+BYTEA NOT NULL", SQL)
    assert "company_id   UUID NOT NULL REFERENCES caratloop.companies(id)" in SQL

    check = re.search(r"CONSTRAINT chk_attachment_content_type CHECK \((.*?)\n    \]\)", SQL, re.S).group(1)
    assert set(re.findall(r"'([^']+)'::character varying", check)) == ALLOWED_TYPES

    assert 'revision = "0019"' in VERSION and 'down_revision = "0018"' in VERSION
    assert "0019_document_attachments.sql" in VERSION
    assert "DROP TABLE IF EXISTS caratloop.document_attachments" in VERSION


def test_there_is_no_endpoint_to_change_or_remove_a_stored_file():
    assert {(r.path, tuple(sorted(r.methods))) for r in api.router.routes} == {
        ("/attachments", ("POST",)), ("/attachments/{attachment_id}", ("GET",))}
    assert "UPDATE caratloop.document_attachments" not in SRC
    # The one DELETE is the clean-up of files no bill points at, pinned below.
    assert SRC.count("DELETE FROM caratloop.document_attachments") == 1
    assert SRC.count("DELETE FROM") == 1


# ── uploads that never got a bill ────────────────────────────────────────────
def _stored(store, age_hours=0.0, company=COMPANY_A):
    """A file uploaded ``age_hours`` ago, as the INSERT left it; returns its id.

    Put in the table directly: every upload through the endpoint runs the
    clean-up, which is the thing under test.
    """
    attachment_id = str(uuid4())
    store.rows[attachment_id] = {
        "cid": str(company), "file_name": "bill.pdf", "content_type": "application/pdf",
        "size_bytes": len(PDF), "content": PDF, "uid": str(uuid4()),
        "created_at": store.now - timedelta(hours=age_hours),
    }
    return attachment_id


def _bill(store, attachment_id, company=None, status="Posted", fiscal_year="2026-27", url=None):
    store.bills.append({
        "company_id": str(company or COMPANY_A), "status": status, "fiscal_year": fiscal_year,
        "attachment_url": attachment_url(attachment_id) if url is None else url,
    })


def test_the_grace_period_is_a_day():
    assert ORPHAN_GRACE_HOURS == 24


def test_a_file_is_an_orphan_once_it_is_a_day_old_and_on_no_bill():
    now = datetime(2026, 12, 21, 11, 0, tzinfo=timezone.utc)
    mine, other = uuid4(), uuid4()
    old = now - timedelta(hours=ORPHAN_GRACE_HOURS, seconds=1)

    assert is_orphaned(mine, old, now, []) is True
    assert is_orphaned(mine, old, now, [attachment_url(other), None, "", "/uploads/1734690000000_bill.pdf"]) is True
    # Within the grace period, the last second included: the bill may still be being typed.
    assert is_orphaned(mine, now - timedelta(hours=ORPHAN_GRACE_HOURS), now, []) is False
    assert is_orphaned(mine, now - timedelta(minutes=5), now, []) is False
    assert is_orphaned(mine, now, now, []) is False
    # On a bill: kept however old it is, and however the bill spells the id.
    years_ago = now - timedelta(days=3 * 365)
    assert is_orphaned(mine, years_ago, now, [attachment_url(mine)]) is False
    assert is_orphaned(mine, years_ago, now, [attachment_url(other), attachment_url(mine)]) is False
    assert is_orphaned(mine, years_ago, now, [attachment_url(mine).upper()]) is False
    assert is_orphaned(mine, years_ago, now, [f"  {attachment_url(mine)} "]) is False
    # The id is compared as the URL the helpers build, whether a UUID or its text.
    assert is_orphaned(str(mine), years_ago, now, [attachment_url(mine)]) is False


def test_an_old_file_on_no_bill_is_removed_by_the_next_upload(erp):
    client, store, _ = erp
    replaced = _stored(store, age_hours=25)
    never_saved = _stored(store, age_hours=24 * 90)

    res = _upload(client, PNG, "image/png", "stone photo.png")
    assert res.status_code == 200, res.text
    body = res.json()
    # The answer is the same as before the clean-up existed.
    assert set(body) == {"id", "file_name", "content_type", "size_bytes", "url"}
    assert body["url"] == attachment_url(body["id"]) and body["file_name"] == "stone photo.png"

    assert set(store.rows) == {body["id"]}, "both orphans go, the new file stays"
    assert store.rows[body["id"]]["content"] == PNG
    assert client.get(attachment_url(replaced)).status_code == 404
    assert client.get(attachment_url(never_saved)).status_code == 404
    assert client.get(body["url"]).status_code == 200


@pytest.mark.parametrize("bill", [
    {},                                              # an ordinary posted bill
    {"status": "Cancelled"},
    {"status": "Amended"},                           # replaced by an amended bill that may carry another scan
    {"status": "Draft"},
    {"fiscal_year": "2021-22"},                      # a closed year
    {"status": "Cancelled", "fiscal_year": "2019-20"},
    {"company": COMPANY_B},                          # any bill at all protects the file
])
def test_an_old_file_that_a_bill_points_at_is_kept(erp, bill):
    client, store, _ = erp
    on_a_bill = _stored(store, age_hours=24 * 400)
    orphan = _stored(store, age_hours=24 * 400)
    _bill(store, on_a_bill, **bill)
    _bill(store, uuid4())                            # a bill with some other scan
    store.bills.append({"company_id": str(COMPANY_A), "status": "Posted", "fiscal_year": "2026-27", "attachment_url": None})

    new = _upload(client, PDF).json()["id"]
    assert set(store.rows) == {on_a_bill, new}
    assert orphan not in store.rows
    assert client.get(attachment_url(on_a_bill)).status_code == 200


@pytest.mark.parametrize("spelling", [str.upper, lambda url: f" {url} "])
def test_a_bill_protects_its_file_however_the_url_is_spelt(erp, spelling):
    # stored_attachment_url accepts an upper-case id and strips blanks, and the
    # download works for both, so the clean-up must read them as a reference too.
    client, store, _ = erp
    on_a_bill = _stored(store, age_hours=48)
    url = spelling(attachment_url(on_a_bill))
    assert url != attachment_url(on_a_bill) and stored_attachment_url(url) is not None
    _bill(store, on_a_bill, url=url)
    _upload(client, PDF)
    assert on_a_bill in store.rows


def test_a_recent_file_on_no_bill_is_kept(erp):
    client, store, _ = erp
    just_now = _stored(store)
    this_morning = _stored(store, age_hours=3)
    at_the_limit = _stored(store, age_hours=ORPHAN_GRACE_HOURS)
    past_the_limit = _stored(store, age_hours=ORPHAN_GRACE_HOURS + 0.01)

    new = _upload(client, PDF).json()["id"]
    assert set(store.rows) == {just_now, this_morning, at_the_limit, new}
    assert past_the_limit not in store.rows


def test_another_companys_files_are_never_touched(erp):
    client, store, sign_in = erp
    theirs_old = _stored(store, age_hours=24 * 30, company=COMPANY_B)
    theirs_new = _stored(store, company=COMPANY_B)
    mine_old = _stored(store, age_hours=24 * 30)

    mine_new = _upload(client, PDF).json()["id"]    # signed in as company A
    assert set(store.rows) == {theirs_old, theirs_new, mine_new}, "company A's upload cleared only company A"
    assert store.rows[theirs_old]["cid"] == str(COMPANY_B)

    sign_in(OWNER_B)                                 # company B's own upload clears company B's orphan
    theirs_latest = _upload(client, PDF).json()["id"]
    assert set(store.rows) == {theirs_new, theirs_latest, mine_new}


def test_a_refused_upload_clears_nothing(erp):
    client, store, _ = erp
    orphan = _stored(store, age_hours=48)
    assert _upload(client, EXE).status_code == 415
    assert _upload(client, b"").status_code == 400
    assert orphan in store.rows and store.deletes == 0 and store.savepoints == 0


def test_a_failed_clean_up_does_not_fail_the_upload(erp, caplog):
    client, store, _ = erp
    orphan = _stored(store, age_hours=48)
    store.fail_cleanup = True

    with caplog.at_level(logging.WARNING, logger=api.logger.name):
        res = _upload(client, JPEG, "image/jpeg", "scan.jpg")
    assert res.status_code == 200, res.text
    body = res.json()
    assert set(body) == {"id", "file_name", "content_type", "size_bytes", "url"}
    # The new file is stored and committed; the orphan waits for a later upload.
    assert store.rows[body["id"]]["content"] == JPEG and orphan in store.rows
    assert store.commits == 1
    assert store.savepoint_rollbacks == 1 and not store.aborted
    assert any("attachments failed" in r.getMessage() for r in caplog.records)

    store.fail_cleanup = False
    _upload(client, PDF)
    assert orphan not in store.rows


def test_the_clean_up_shares_the_uploads_transaction_under_a_savepoint(erp):
    client, store, _ = erp
    _upload(client, PDF)
    assert (store.deletes, store.savepoints, store.commits) == (1, 1, 1)

    # The stand-in is right to call a transaction broken after a failed
    # statement: without the savepoint the same failure loses the upload.
    class NoSavepoint:
        async def __aenter__(self):
            return self

        async def __aexit__(self, *exc):
            return False

    store.begin_nested = NoSavepoint
    store.fail_cleanup = True
    with pytest.raises(RuntimeError, match="transaction is aborted"):
        _upload(client, PDF)
    assert store.commits == 1

    body = SRC.split("async def remove_orphaned_attachments", 1)[1].split("\n@router.post", 1)[0]
    assert body.index("async with db.begin_nested():") < body.index("DELETE FROM caratloop.document_attachments")
    upload = SRC.split("async def upload_attachment", 1)[1].split("\n@router.get", 1)[0]
    assert (upload.index("verified_content_type(") < upload.index("INSERT INTO caratloop.document_attachments")
            < upload.index("await remove_orphaned_attachments(db, current_user[\"company_id\"])")
            < upload.index("await db.commit()"))
    assert upload.count("await db.commit()") == 1


def test_the_clean_up_sql_is_scoped_to_the_company_and_spares_every_bill():
    statement = " ".join(SRC.split("DELETE FROM caratloop.document_attachments", 1)[1].split('"""', 1)[0].split())
    conditions = statement.split("WHERE", 1)[1].strip()
    assert conditions == f"{ORPHAN_COMPANY} AND {ORPHAN_AGE} AND {ORPHAN_UNREFERENCED}", "all three, joined by AND, and nothing else"
    # The bill check has no filter of its own: a cancelled or amended bill, a
    # bill of a closed year, and any other bill all keep their scan.
    subquery = ORPHAN_UNREFERENCED.split("WHERE", 1)[1]
    for narrowing in ("status", "fiscal_year", "company_id", " AND ", " OR "):
        assert narrowing not in subquery, narrowing
    # The values are bound, and come from the constants in app/core/attachments.py.
    assert '{"cid": str(company_id), "grace_hours": ORPHAN_GRACE_HOURS, "url_prefix": URL_PREFIX}' in SRC
    assert URL_PREFIX == attachment_url("") == URL_PREFIX.lower(), "the SQL lower-cases the bill's side only"
    assert "/api/v1/attachments/" not in SRC.split('"""', 2)[2], "the URL shape is not repeated in the endpoint module"


def test_only_purchase_bills_hold_an_attachment_url():
    # The clean-up protects what purchase_invoices.attachment_url points at.
    # A second column that stores an attachment URL must be added to its
    # NOT EXISTS, or the files it points at are deleted after a day.
    holders = set()
    for path in sorted((ROOT / "migrations" / "sql").glob("*.sql")):
        ddl = io.open(path, encoding="utf-8").read()
        for table, columns in re.findall(r"CREATE TABLE (?:IF NOT EXISTS )?caratloop\.(\w+) \((.*?)\n\);", ddl, re.S):
            if re.search(r"^\s*attachment\w*\s", columns, re.M | re.I):
                holders.add(table)
        for table, column in re.findall(r"ALTER TABLE (?:IF EXISTS )?(?:ONLY )?caratloop\.(\w+)\s+ADD COLUMN (?:IF NOT EXISTS )?(\w+)", ddl, re.I):
            if column.lower().startswith("attachment"):
                holders.add(table)
    assert holders == {"purchase_invoices"}
    users = sorted(p.name for p in (ROOT / "app").rglob("*.py") if "stored_attachment_url" in io.open(p, encoding="utf-8").read())
    assert users == ["attachments.py", "purchases.py"], "another module now stores an attachment URL"
