-- Four tables from the legacy baseline that nothing uses.
--
-- They were created in 0001 for a design the application never adopted. No
-- endpoint, function, view or report reads or writes them; the only objects
-- attached to them are their own keys, indexes and audit triggers:
--
--   payment_receipts, payment_allocations
--       Receipts and payments are journal entries (entry_type 'Receipt' /
--       'Payment'), and an invoice is settled through its amount_paid.
--   debit_notes
--       A debit note is a journal entry with ref_type 'DebitNote' against
--       the purchase invoice (vouchers.py).
--   job_work_orders
--       Job work runs on job_work_challans and job_work_receipts (0009).
--
-- An unused table is not harmless: it shows up in every schema listing, in
-- backups and in the database documents, and the next reader has to work out
-- whether it matters. Each table is dropped only when it holds no rows. A
-- table that does hold rows is left exactly as it is and a warning is
-- logged, so this migration cannot lose data and cannot fail a deploy.
-- payment_allocations goes first because it references payment_receipts.

DO $$
DECLARE
    n BIGINT;
BEGIN
    IF to_regclass('caratloop.payment_allocations') IS NOT NULL THEN
        SELECT count(*) INTO n FROM caratloop.payment_allocations;
        IF n = 0 THEN
            EXECUTE 'DROP TABLE caratloop.payment_allocations';
        ELSE
            RAISE WARNING 'caratloop.payment_allocations holds % row(s); left in place', n;
        END IF;
    END IF;

    IF to_regclass('caratloop.payment_receipts') IS NOT NULL
       AND to_regclass('caratloop.payment_allocations') IS NULL THEN
        SELECT count(*) INTO n FROM caratloop.payment_receipts;
        IF n = 0 THEN
            EXECUTE 'DROP TABLE caratloop.payment_receipts';
        ELSE
            RAISE WARNING 'caratloop.payment_receipts holds % row(s); left in place', n;
        END IF;
    END IF;

    IF to_regclass('caratloop.debit_notes') IS NOT NULL THEN
        SELECT count(*) INTO n FROM caratloop.debit_notes;
        IF n = 0 THEN
            EXECUTE 'DROP TABLE caratloop.debit_notes';
        ELSE
            RAISE WARNING 'caratloop.debit_notes holds % row(s); left in place', n;
        END IF;
    END IF;

    IF to_regclass('caratloop.job_work_orders') IS NOT NULL THEN
        SELECT count(*) INTO n FROM caratloop.job_work_orders;
        IF n = 0 THEN
            EXECUTE 'DROP TABLE caratloop.job_work_orders';
        ELSE
            RAISE WARNING 'caratloop.job_work_orders holds % row(s); left in place', n;
        END IF;
    END IF;
END $$;
