-- Bill scans that are actually kept.
--
-- purchase_invoices.attachment_url has existed since the baseline, but the
-- purchases screen only invented a path for it ("/uploads/<time>_<name>") and
-- threw the file away, so a bill marked "Attached" had nothing behind it.
--
-- document_attachments holds the file itself. The ERP has no object storage
-- configured and a supplier's bill is small (the API refuses anything over
-- 5 MB), so the bytes live in PostgreSQL beside the books they support and
-- are covered by the same backup. A bill points at its scan through
-- attachment_url = '/api/v1/attachments/<id>'; values of any other shape are
-- placeholders left from before and mean "no scan stored".
--
-- content_type is what the API found in the file's leading bytes, never what
-- the browser claimed, and the CHECK keeps it to the four types the API
-- accepts (app/api/v1/attachments.py; tests/test_attachments.py compares the
-- two lists).
--
-- No audit trigger on this table: fn_audit_trigger copies the whole row into
-- audit_log as JSON, which would store every scan a second time, hex-encoded.
-- uploaded_by and created_at record who added the file and when, and the API
-- offers no way to change or delete a row.

CREATE TABLE IF NOT EXISTS caratloop.document_attachments (
    id           UUID PRIMARY KEY DEFAULT public.uuid_generate_v4(),
    company_id   UUID NOT NULL REFERENCES caratloop.companies(id),
    file_name    VARCHAR(160) NOT NULL,
    content_type VARCHAR(40) NOT NULL,
    size_bytes   INTEGER NOT NULL,
    content      BYTEA NOT NULL,
    uploaded_by  UUID NOT NULL REFERENCES caratloop.users(id),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT chk_attachment_content_type CHECK (((content_type)::text = ANY ((ARRAY[
        'application/pdf'::character varying,
        'image/jpeg'::character varying,
        'image/png'::character varying,
        'image/webp'::character varying
    ])::text[]))),
    CONSTRAINT chk_attachment_size CHECK (size_bytes > 0 AND size_bytes = octet_length(content))
);

-- PDF, JPEG, PNG and WebP are already compressed; EXTERNAL stores them out of
-- line without spending CPU on a second compression that gains nothing.
ALTER TABLE caratloop.document_attachments ALTER COLUMN content SET STORAGE EXTERNAL;
