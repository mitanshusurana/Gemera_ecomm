"""
Caratloop ERP — Document attachments (bill scans)

* ``POST /attachments?file_name=...`` stores one file. The request body is
  the file itself, not a multipart form, with its type in ``Content-Type``.
  At most 5 MB; PDF, JPEG, PNG or WebP only, decided from the file's leading
  bytes. Answers with the ``url`` a document should keep, which today is a
  purchase bill's ``attachment_url``.
* ``GET /attachments/{id}`` returns the file to a signed-in user of the
  company that uploaded it. Another company's id answers 404, the same as an
  id that does not exist, so the endpoint cannot be used to find out which
  ids are taken.

The file is kept in PostgreSQL (caratloop.document_attachments, migration
0019): the ERP has no object storage, and a bill scan is small. There is no
update and no delete endpoint; a corrected scan is a new upload and the bill
is pointed at it.

A scan is uploaded when it is chosen, before its bill is saved, so a scan
that is replaced, removed or never saved has no bill. Each upload clears the
caller's company of such files once they are a day old
(``remove_orphaned_attachments``). A file that any purchase bill points at is
never removed. The rules themselves are in app/core/attachments.py.
"""
import logging
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Query, Request, Response
from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.attachments import (
    ALLOWED_TYPES,
    MAX_BYTES,
    ORPHAN_GRACE_HOURS,
    URL_PREFIX,
    attachment_url,
    check_size,
    content_disposition,
    sanitise_file_name,
    verified_content_type,
)
from app.core.database import get_db
from app.core.roles import CAN_POST, require
from app.core.security import get_current_user

logger = logging.getLogger(__name__)

router = APIRouter(tags=["Attachments"])


async def read_body(request: Request) -> bytes:
    """The request body, refused as soon as it is known to be over the limit.

    ``await request.body()`` would first hold the whole upload in memory,
    whatever its size, and only then let it be measured. The declared length
    is checked before a byte is read, and the stream is counted as it
    arrives for a caller that declared none or declared it wrongly.
    """
    declared = request.headers.get("content-length", "")
    if declared.isdigit():
        check_size(int(declared))
    chunks, total = [], 0
    async for chunk in request.stream():
        total += len(chunk)
        if total > MAX_BYTES:
            check_size(total)
        chunks.append(chunk)
    return b"".join(chunks)


async def remove_orphaned_attachments(db: AsyncSession, company_id) -> int:
    """Delete this company's stored files that no bill points at; returns how many.

    The rule is ``is_orphaned`` in app/core/attachments.py, applied in SQL:

    * only the caller's company;
    * only rows older than ORPHAN_GRACE_HOURS, so a scan chosen for a bill
      that is still being typed is left alone;
    * never a row whose URL is on a purchase bill. The check looks at every
      bill there is, with no filter on status, fiscal year or company: a
      cancelled or amended bill, or one in a closed year, keeps its scan.
      purchase_invoices.attachment_url is the only column that holds an
      attachment URL; a second one must be added to this check.

    Run inside the caller's transaction, under a savepoint. A statement that
    fails leaves a PostgreSQL transaction refusing every later statement,
    the commit included, so catching the error alone would lose the upload
    that is waiting to be committed. Rolling back to the savepoint undoes
    only the clean-up; the failure is logged and the upload goes on.
    """
    try:
        async with db.begin_nested():
            res = await db.execute(
                text("""
                    DELETE FROM caratloop.document_attachments AS da
                    WHERE da.company_id = :cid
                      AND da.created_at < now() - make_interval(hours => CAST(:grace_hours AS INTEGER))
                      AND NOT EXISTS (
                          SELECT 1
                          FROM caratloop.purchase_invoices pi
                          WHERE lower(btrim(pi.attachment_url)) = CAST(:url_prefix AS TEXT) || CAST(da.id AS TEXT)
                      )
                """),
                {"cid": str(company_id), "grace_hours": ORPHAN_GRACE_HOURS, "url_prefix": URL_PREFIX},
            )
            return res.rowcount or 0
    except Exception:
        logger.warning("Clearing unreferenced attachments failed; the upload is not affected", exc_info=True)
        return 0


@router.post("/attachments", dependencies=[Depends(require(*CAN_POST))])
async def upload_attachment(
    request: Request,
    file_name: str = Query(default="", max_length=1000),
    db: AsyncSession = Depends(get_db),
    current_user: dict = Depends(get_current_user),
):
    """Store a bill scan and return the URL to keep on the bill."""
    data = await read_body(request)
    check_size(len(data))
    content_type = verified_content_type(request.headers.get("content-type"), data)
    name = sanitise_file_name(file_name, content_type)

    res = await db.execute(
        text("""
            INSERT INTO caratloop.document_attachments (
                company_id, file_name, content_type, size_bytes, content, uploaded_by
            ) VALUES (
                :cid, :file_name, :content_type, :size_bytes, :content, :uid
            )
            RETURNING id
        """),
        {
            "cid": str(current_user["company_id"]),
            "file_name": name,
            "content_type": content_type,
            "size_bytes": len(data),
            "content": data,
            "uid": str(current_user["id"]),
        },
    )
    attachment_id = res.scalar()
    removed = await remove_orphaned_attachments(db, current_user["company_id"])
    await db.commit()
    logger.info("Attachment %s stored: %s, %d bytes", attachment_id, content_type, len(data))
    if removed:
        logger.info("Removed %d attachment(s) older than %d hours that no bill points at", removed, ORPHAN_GRACE_HOURS)

    return {
        "id": str(attachment_id),
        "file_name": name,
        "content_type": content_type,
        "size_bytes": len(data),
        "url": attachment_url(attachment_id),
    }


@router.get("/attachments/{attachment_id}")
async def download_attachment(
    attachment_id: UUID,
    db: AsyncSession = Depends(get_db),
    current_user: dict = Depends(get_current_user),
):
    """Return a stored file to a user of the company it belongs to."""
    res = await db.execute(
        text("""
            SELECT file_name, content_type, content
            FROM caratloop.document_attachments
            WHERE id = :id AND company_id = :cid
        """),
        {"id": str(attachment_id), "cid": str(current_user["company_id"])},
    )
    row = res.mappings().first()
    if row is None:
        raise HTTPException(status_code=404, detail="Attachment not found")

    # The CHECK keeps content_type to the accepted list; if a row ever says
    # otherwise it is served as an opaque download, never as a page.
    media_type = row["content_type"] if row["content_type"] in ALLOWED_TYPES else "application/octet-stream"
    return Response(
        content=bytes(row["content"]),
        media_type=media_type,
        headers={
            "Content-Disposition": content_disposition(row["file_name"]),
            # The stored type is the last word: a browser must not look inside
            # the bytes and decide the file is something it can run.
            "X-Content-Type-Options": "nosniff",
            # Books of account are private to the company; no shared cache.
            "Cache-Control": "private, no-store",
        },
    )
