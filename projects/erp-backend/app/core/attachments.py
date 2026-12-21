"""Document attachments: the rules, without the database.

A purchase bill can carry a scan of the supplier's paper bill. The file is
kept in caratloop.document_attachments (migration 0019) and the bill points
at it through attachment_url = '/api/v1/attachments/<id>'.

Everything here is pure so it can be tested without Postgres: the size
limit, the type check, the file-name clean-up, the header the file is
served with and the rule for which stored files are orphans. The endpoints
in app/api/v1/attachments.py do the reading and writing.

What a browser says about a file is not evidence. The Content-Type header
and the file name both come from the caller, so the type is decided from the
file's leading bytes and the name is rebuilt from the characters worth
keeping. A file whose bytes are not one of the four accepted types is
refused whatever it is called.
"""

from __future__ import annotations

import re
import unicodedata
from datetime import datetime, timedelta
from typing import Iterable, Optional
from urllib.parse import quote

from fastapi import HTTPException

# A supplier's bill is a page or two. 5 MB holds a phone photograph or a
# multi-page scan; anything larger is the wrong file.
MAX_BYTES = 5 * 1024 * 1024

# Stored type -> the file extensions that go with it, the preferred one first.
# The keys are the vocabulary of chk_attachment_content_type.
EXTENSIONS: dict[str, tuple[str, ...]] = {
    "application/pdf": ("pdf",),
    "image/jpeg": ("jpg", "jpeg"),
    "image/png": ("png",),
    "image/webp": ("webp",),
}
ALLOWED_TYPES: frozenset[str] = frozenset(EXTENSIONS)

# Spellings some browsers and scanners send for the same thing.
_TYPE_ALIASES = {
    "image/jpg": "image/jpeg",
    "image/pjpeg": "image/jpeg",
    "application/x-pdf": "application/pdf",
}

ACCEPTED_TEXT = "PDF, JPEG, PNG or WebP"

# file_name is VARCHAR(160); the limit here leaves room and keeps a name
# readable in a table cell.
MAX_NAME_LENGTH = 120
DEFAULT_STEM = "bill-scan"

URL_PREFIX = "/api/v1/attachments/"
_URL_RE = re.compile(
    r"^/api/v1/attachments/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$",
    re.I,
)


def attachment_url(attachment_id) -> str:
    return f"{URL_PREFIX}{attachment_id}"


def stored_attachment_url(value: Optional[str]) -> Optional[str]:
    """The value if it points at a stored attachment, otherwise None.

    Before files were stored, the purchases screen saved an invented path
    ('/uploads/<time>_<name>') in purchase_invoices.attachment_url. Nothing
    was ever behind those, so they, an empty string and any other text all
    mean "no scan".
    """
    v = (value or "").strip()
    return v if _URL_RE.match(v) else None


# A scan is uploaded when it is chosen, before its bill is saved. One that is
# replaced, removed or left on a bill that is never saved has nothing pointing
# at it. Such a file is cleared on a later upload, but only once it is this
# many hours old: until then its bill may still be being typed.
ORPHAN_GRACE_HOURS = 24


def is_orphaned(attachment_id, created_at: datetime, now: datetime, bill_urls: Iterable[Optional[str]]) -> bool:
    """Whether a stored file may be cleared: past the grace period and on no bill.

    ``bill_urls`` is every purchase bill's attachment_url, whatever the bill's
    status or year: a cancelled or amended bill, or one in a closed year,
    still keeps its scan. The comparison ignores letter case because a UUID
    may be written either way and both open the same file.

    The upload endpoint applies this rule in SQL (the DELETE in
    app/api/v1/attachments.py); it is written out here so it can be tested
    without Postgres.
    """
    if now - created_at <= timedelta(hours=ORPHAN_GRACE_HOURS):
        return False
    own = attachment_url(attachment_id).lower()
    return not any((stored_attachment_url(url) or "").lower() == own for url in bill_urls)


def check_size(size: int) -> None:
    if size <= 0:
        raise HTTPException(status_code=400, detail="The file is empty.")
    if size > MAX_BYTES:
        raise HTTPException(
            status_code=413,
            detail="The file is larger than 5 MB. Scan it at a lower resolution or attach a smaller file.",
        )


def sniff_content_type(data: bytes) -> Optional[str]:
    """The type the leading bytes say the file is, or None."""
    if data.startswith(b"%PDF-"):
        return "application/pdf"
    if data.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if data.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "image/webp"
    return None


def declared_content_type(header: Optional[str]) -> str:
    """The media type in a Content-Type header, lower-cased, without parameters."""
    base = (header or "").split(";", 1)[0].strip().lower()
    return _TYPE_ALIASES.get(base, base)


def verified_content_type(header: Optional[str], data: bytes) -> str:
    """The type to store: what the bytes are, provided the caller said the same.

    Raises 415 when the declared type is not accepted, when the bytes are not
    one of the accepted types, or when the two disagree (a .exe renamed and
    sent as image/png, or a PDF sent as a JPEG).
    """
    declared = declared_content_type(header)
    if declared not in ALLOWED_TYPES:
        raise HTTPException(status_code=415, detail=f"Only {ACCEPTED_TEXT} files can be attached.")
    found = sniff_content_type(data)
    if found is None:
        raise HTTPException(
            status_code=415,
            detail=f"This file is not a {ACCEPTED_TEXT}: its contents do not match any of them.",
        )
    if found != declared:
        raise HTTPException(
            status_code=415,
            detail=f"The file was sent as {declared} but its contents are {found}.",
        )
    return found


def _keep(ch: str) -> bool:
    # Letters, marks and digits of any script (a Devanagari name keeps its
    # matras), plus the few punctuation marks a file name needs.
    return ch in " ._-()" or unicodedata.category(ch)[0] in "LMN"


def sanitise_file_name(raw: Optional[str], content_type: str) -> str:
    """A display name that is safe to store and to put in a response header.

    * any directory part is dropped, for both / and \\ ('C:\\fakepath\\a.pdf',
      '../../etc/passwd');
    * every character that is not a letter, digit, space or one of . _ - ( )
      becomes an underscore, which removes quotes, control characters and
      line breaks;
    * leading dots are stripped, so the result is never '.', '..' or hidden;
    * the extension is made to agree with the verified type: 'bill.exe' holding
      a PDF is stored as 'bill.exe.pdf';
    * the result is at most MAX_NAME_LENGTH characters, extension included.
    """
    name = unicodedata.normalize("NFC", raw or "")
    name = name.replace("\\", "/").rsplit("/", 1)[-1]
    name = "".join(ch if _keep(ch) else "_" for ch in name)
    name = re.sub(r" {2,}", " ", name)
    name = re.sub(r"_{2,}", "_", name)
    name = name.rstrip(" .")

    extensions = EXTENSIONS[content_type]
    stem, dot, ext = name.rpartition(".")
    if dot and ext.lower() in extensions:
        ext = ext.lower()
    else:
        stem, ext = name, extensions[0]

    # Stripped at both ends, before and after the cut, so cleaning a cleaned
    # name changes nothing.
    stem = stem.strip(" ._")[: MAX_NAME_LENGTH - len(ext) - 1].rstrip(" ._") or DEFAULT_STEM
    return f"{stem}.{ext}"


def content_disposition(file_name: str) -> str:
    """'inline' with the file name, for the download response.

    The quoted name is restricted to plain ASCII here, not trusted to be
    clean because it came from the database: a quote or a line break in a
    header value would let a file name rewrite the response. A name in
    another script is carried in the RFC 5987 form beside it.
    """
    ascii_name = re.sub(r"[^A-Za-z0-9 ._()-]", "_", file_name) or DEFAULT_STEM
    value = f'inline; filename="{ascii_name}"'
    if ascii_name != file_name:
        value += "; filename*=UTF-8''" + quote(file_name, safe="")
    return value
